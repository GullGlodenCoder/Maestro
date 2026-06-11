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

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.io.IOException

/**
 * Installs the native `agent.so` required by the HarmonyOS uitest daemon onto a device.
 *
 * ### Why this class exists
 * The uitest daemon launched by `uitest start-daemon singleness` depends on a native
 * `agent.so` at `/data/local/tmp/agent.so` on the device. Maestro cannot vendor that
 * binary in its Apache-2.0 source tree because the binary derives from the HarmonyOS SDK
 * (a proprietary artifact). Instead, this class performs a **user-initiated fetch**: it
 * downloads the `hmdriver2` Python wheel from PyPI on the user's machine, extracts the
 * versioned agent asset bundled inside, and pushes it to the device via `hdc file send`.
 */
class HarmonyAgentInstaller {

    companion object {
        private val AGENT_ENTRY_REGEX =
            Regex("""hmdriver2/assets/uitest_agent_v([0-9]+(?:\.[0-9]+)*)\.so""")

        private val MAPPER = jacksonObjectMapper()

        private val VERSION_COMPARATOR = Comparator<List<Int>> { a, b ->
            for (i in 0 until maxOf(a.size, b.size)) {
                val cmp = (a.getOrElse(i) { 0 }).compareTo(b.getOrElse(i) { 0 })
                if (cmp != 0) return@Comparator cmp
            }
            0
        }

        /**
         * Pick the highest-versioned agent asset entry from wheel [entryNames], or `null`
         * if no entry matches `hmdriver2/assets/uitest_agent_v*.so`.
         *
         * Version segments are compared numerically (so `v1.10` > `v1.2`).
         */
        fun pickLatestAgentAsset(entryNames: List<String>): String? =
            entryNames
                .mapNotNull { name ->
                    AGENT_ENTRY_REGEX.matchEntire(name)?.let { m ->
                        name to m.groupValues[1].split(".").map { it.toInt() }
                    }
                }
                .maxWithOrNull(compareBy(VERSION_COMPARATOR) { it.second })
                ?.first

        /**
         * Parse the PyPI JSON-API payload and return the URL of the latest release's wheel.
         *
         * @throws IOException if the payload contains no `bdist_wheel` artifact.
         */
        fun parseWheelUrl(pypiJson: String): String {
            val root = MAPPER.readTree(pypiJson)
            val wheel = root.path("urls").firstOrNull {
                it.path("packagetype").asText() == "bdist_wheel"
            } ?: throw IOException(
                "hmdriver2 release on PyPI has no wheel (bdist_wheel) artifact"
            )
            return wheel.path("url").asText()
        }
    }
}
