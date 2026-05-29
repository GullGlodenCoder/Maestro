/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

package maestro.harmony

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.util.concurrent.ConcurrentHashMap

/**
 * Holds the resolved launch target for a HarmonyOS bundle.
 *
 * @param bundle     Bundle name (e.g. "com.huawei.hmos.calculator")
 * @param ability    Short or qualified ability name as stored in abilityInfos
 *                   (e.g. "CalculatorAbility" or "com.huawei.hmos.settings.MainAbility")
 * @param module     Module name from the entry hapModuleInfo (e.g. "phone")
 */
data class AbilityInfo(
    val bundle: String,
    val ability: String,
    val module: String,
)

/**
 * Resolves and caches the main ability information for HarmonyOS bundles.
 *
 * Parsing strategy (based on P0 device facts):
 *  1. Run `bm dump -n <bundle>` via [HdcClient.shell].
 *  2. Strip the leading `<bundle>:` prefix line to extract the JSON body.
 *  3. Locate the entry hapModuleInfo by matching [entryModuleName] (or [mainEntry]).
 *  4. Within that module, find the ability whose stored name exactly equals [mainAbility]
 *     OR whose stored name is the last dot-delimited segment of [mainAbility].
 *     Use the stored name verbatim (this is what `aa start -a` expects).
 *  5. Return the [AbilityInfo] and cache it per bundle.
 *
 * The two observed patterns on-device:
 *  - Calculator: mainAbility = "com.huawei.hmos.calculator.CalculatorAbility",
 *                abilityInfos[0].name = "CalculatorAbility" → use short name
 *  - Settings:   mainAbility = "com.huawei.hmos.settings.MainAbility",
 *                abilityInfos[X].name = "com.huawei.hmos.settings.MainAbility" → use full name
 */
class HarmonyAppManager(private val hdc: HdcClient) {

    private val cache = ConcurrentHashMap<String, AbilityInfo>()
    private val mapper = jacksonObjectMapper()

    /**
     * Resolve the main ability info for [bundle], with per-bundle caching.
     *
     * @throws IllegalArgumentException if the bundle is not installed or the dump cannot be parsed.
     */
    fun resolveMainAbility(bundle: String): AbilityInfo {
        return cache.getOrPut(bundle) { fetchAndParse(bundle) }
    }

    private fun fetchAndParse(bundle: String): AbilityInfo {
        val raw = hdc.shell("bm dump -n ${shellQuote(bundle)}")
        val json = stripBundlePrefix(raw)
        val root: JsonNode = try {
            mapper.readTree(json)
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "HarmonyAppManager: failed to parse `bm dump -n $bundle` output: ${e.message}"
            )
        }

        // Determine the entry module name
        val entryModuleName = root.path("entryModuleName").asText()
            .takeIf { it.isNotBlank() }
            ?: root.path("mainEntry").asText()
                .takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException(
                "HarmonyAppManager: entryModuleName/mainEntry not found in bm dump for $bundle"
            )

        // Locate the entry hapModuleInfo
        val hapModules = root.path("hapModuleInfos")
        if (hapModules.isMissingNode || !hapModules.isArray) {
            throw IllegalArgumentException(
                "HarmonyAppManager: hapModuleInfos not found in bm dump for $bundle"
            )
        }

        val entryModule = hapModules.firstOrNull { node ->
            node.path("moduleName").asText() == entryModuleName
        } ?: throw IllegalArgumentException(
            "HarmonyAppManager: entry module '$entryModuleName' not found in hapModuleInfos for $bundle"
        )

        val mainAbility = entryModule.path("mainAbility").asText()
            .takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException(
                "HarmonyAppManager: mainAbility not found in entry module for $bundle"
            )

        // Resolve the ability name that `aa start -a` will accept
        val abilityName = resolveAbilityName(entryModule, mainAbility, bundle)

        return AbilityInfo(
            bundle = bundle,
            ability = abilityName,
            module = entryModuleName,
        )
    }

    /**
     * Find the correct ability name string for `aa start -a` from the abilityInfos list.
     *
     * HarmonyOS `aa start` requires the ability name as stored in abilityInfos (which may be
     * either the short class name or the fully qualified name, depending on the app). We find
     * the abilityInfos entry that corresponds to [mainAbility] and return its stored name.
     *
     * Matching rules (in priority order):
     *  1. Exact match: abilityInfo.name == mainAbility
     *  2. Suffix match: mainAbility.endsWith("." + abilityInfo.name)
     *  3. Fallback: return the last dot-segment of mainAbility
     */
    private fun resolveAbilityName(
        entryModule: JsonNode,
        mainAbility: String,
        bundle: String,
    ): String {
        val abilityInfos = entryModule.path("abilityInfos")
        if (!abilityInfos.isMissingNode && abilityInfos.isArray) {
            for (info in abilityInfos) {
                val name = info.path("name").asText()
                if (name.isBlank()) continue
                // Priority 1: exact match (e.g. settings: "com.huawei.hmos.settings.MainAbility")
                if (name == mainAbility) return name
                // Priority 2: mainAbility is fully qualified and this is the short name
                if (mainAbility.endsWith(".$name")) return name
            }
        }
        // Priority 3: fallback — strip the bundle prefix from mainAbility to get the short name
        val shortName = if (mainAbility.startsWith("$bundle.")) {
            mainAbility.removePrefix("$bundle.")
        } else {
            mainAbility.substringAfterLast('.').takeIf { it.isNotBlank() } ?: mainAbility
        }
        return shortName
    }

    /**
     * Strip the `<bundleName>:` prefix line that `bm dump` outputs before the JSON body.
     *
     * Example input:
     * ```
     * com.huawei.hmos.calculator:
     * {
     *   "appId": "..."
     * }
     * ```
     * Returns everything from the first `{` onward.
     */
    private fun stripBundlePrefix(raw: String): String {
        val idx = raw.indexOf('{')
        if (idx < 0) throw IllegalArgumentException(
            "HarmonyAppManager: no JSON object found in bm dump output"
        )
        return raw.substring(idx)
    }
}
