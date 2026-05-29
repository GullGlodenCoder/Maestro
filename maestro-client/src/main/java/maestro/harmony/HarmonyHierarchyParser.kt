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
import maestro.TreeNode

/**
 * Parses a HarmonyOS `uitest dumpLayout` JSON response into a [TreeNode] tree.
 *
 * Handles both top-level shapes produced by `dumpLayout`:
 *  - **Default (merged)**: a single root JSON object `{ "attributes": {...}, "children": [...] }`.
 *    The root is a synthetic empty container (all attribute values `""`); real nodes start at children.
 *  - **`-i` (per-window array)**: a JSON array of window objects.
 *    The array is wrapped under a synthetic root [TreeNode] so callers always receive a single root.
 *
 * Device attribute keys are mapped to the same Maestro attribute keys that [maestro.drivers.AndroidDriver]
 * uses, so all selectors and Maestro Studio work unchanged:
 *
 * | Device key   | Maestro attribute key |
 * |--------------|-----------------------|
 * | `text`       | `"text"`              |
 * | `description`| `"accessibilityText"` |
 * | `id` / `key` | `"resource-id"`       |
 * | `type`       | `"class"`             |
 * | `bounds`     | `"bounds"` (pass-through — already `[x1,y1][x2,y2]`) |
 * | `enabled`, `clickable`, `focused`, `checked`, `selected`, `scrollable` | same key |
 */
class HarmonyHierarchyParser {

    private val mapper = jacksonObjectMapper()

    /**
     * Parse a raw `dumpLayout` JSON string and return the root [TreeNode].
     *
     * @param json the raw JSON string returned by `uitest dumpLayout`
     */
    fun parse(json: String): TreeNode {
        val rootNode = mapper.readTree(json)
        return when {
            rootNode.isArray -> {
                // `-i` top-level array: wrap all window nodes under a synthetic root
                val windowChildren = (0 until rootNode.size()).map { parseNode(rootNode[it]) }
                TreeNode(
                    attributes = mutableMapOf(),
                    children = windowChildren,
                )
            }
            rootNode.isObject -> parseNode(rootNode)
            else -> TreeNode()
        }
    }

    /**
     * Recursively convert a JSON node (object with `"attributes"` and `"children"`) into a [TreeNode].
     */
    private fun parseNode(node: JsonNode): TreeNode {
        val attrsNode = node.get("attributes")
        val maestroAttrs = mutableMapOf<String, String>()

        // --- booleans for typed fields ---
        var clickable: Boolean? = null
        var enabled: Boolean? = null
        var focused: Boolean? = null
        var checked: Boolean? = null
        var selected: Boolean? = null

        if (attrsNode != null && attrsNode.isObject) {
            // text → "text"
            attrsNode.get("text")?.takeUnless { it.isNull }?.asText()?.also {
                if (it.isNotEmpty()) maestroAttrs["text"] = it
            }

            // description → "accessibilityText"
            attrsNode.get("description")?.takeUnless { it.isNull }?.asText()?.also {
                if (it.isNotEmpty()) maestroAttrs["accessibilityText"] = it
            }

            // id (fallback to key) → "resource-id"
            val idVal = attrsNode.get("id")?.takeUnless { it.isNull }?.asText() ?: ""
            val keyVal = attrsNode.get("key")?.takeUnless { it.isNull }?.asText() ?: ""
            val resourceId = idVal.ifEmpty { keyVal }
            if (resourceId.isNotEmpty()) maestroAttrs["resource-id"] = resourceId

            // type → "class"
            attrsNode.get("type")?.takeUnless { it.isNull }?.asText()?.also {
                if (it.isNotEmpty()) maestroAttrs["class"] = it
            }

            // bounds → "bounds" (pass-through)
            attrsNode.get("bounds")?.takeUnless { it.isNull }?.asText()?.also {
                if (it.isNotEmpty()) maestroAttrs["bounds"] = it
            }

            // Boolean string attributes stored as-is in attributes map AND parsed for typed fields
            fun boolAttr(deviceKey: String, maestroKey: String = deviceKey): Boolean? {
                val raw = attrsNode.get(deviceKey)?.takeUnless { it.isNull }?.asText() ?: return null
                if (raw.isEmpty()) return null
                maestroAttrs[maestroKey] = raw
                return raw == "true"
            }

            clickable = boolAttr("clickable")
            enabled = boolAttr("enabled")
            focused = boolAttr("focused")
            checked = boolAttr("checked")
            selected = boolAttr("selected")
            boolAttr("scrollable")
        }

        // Parse children recursively
        val childrenNode = node.get("children")
        val children = if (childrenNode != null && childrenNode.isArray) {
            (0 until childrenNode.size()).map { parseNode(childrenNode[it]) }
        } else {
            emptyList()
        }

        return TreeNode(
            attributes = maestroAttrs,
            children = children,
            clickable = clickable,
            enabled = enabled,
            focused = focused,
            checked = checked,
            selected = selected,
        )
    }
}
