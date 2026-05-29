package maestro.harmony

import com.google.common.truth.Truth.assertThat
import maestro.TreeNode
import org.junit.jupiter.api.Test

class HarmonyHierarchyParserTest {

    private val parser = HarmonyHierarchyParser()

    // -------------------------------------------------------------------------
    // Task 3.1 — fixture-based test
    // -------------------------------------------------------------------------

    @Test
    fun `parses sample into TreeNode with selector fields`() {
        val json = this::class.java.getResource("/harmony/hierarchy-sample.json")!!.readText()
        val tree = parser.parse(json)

        val node = tree.aggregate().first { it.attributes["text"] == "卓易通" }

        assertThat(node.attributes["resource-id"])
            .isEqualTo("AppName_text__卓易通_mp53y50um9lege1p81e")
        assertThat(node.attributes["bounds"])
            .isEqualTo("[300,690][433,732]")
        assertThat(node.attributes["class"])
            .isEqualTo("Text")
    }

    @Test
    fun `parses sample root bounds correctly`() {
        val json = this::class.java.getResource("/harmony/hierarchy-sample.json")!!.readText()
        val tree = parser.parse(json)
        // Root is the synthetic node whose bounds come from the JSON root
        assertThat(tree.attributes["bounds"]).isEqualTo("[0,0][1320,2120]")
    }

    // -------------------------------------------------------------------------
    // Typed booleans
    // -------------------------------------------------------------------------

    @Test
    fun `node with clickable true has typed clickable = true`() {
        val json = this::class.java.getResource("/harmony/hierarchy-sample.json")!!.readText()
        val tree = parser.parse(json)
        // SCBDesktop_Flex_Desktop has clickable=true in the sample
        val node = tree.aggregate().first { it.attributes["resource-id"] == "SCBDesktop_Flex_Desktop" }
        assertThat(node.clickable).isTrue()
        assertThat(node.enabled).isTrue()
    }

    @Test
    fun `node with clickable false has typed clickable = false`() {
        val json = """
            {
              "attributes": {
                "bounds": "[0,0][1320,2120]",
                "text": "",
                "type": "root",
                "id": "",
                "key": "",
                "description": "",
                "clickable": "false",
                "enabled": "true",
                "focused": "false",
                "checked": "false",
                "selected": "false",
                "scrollable": "false"
              },
              "children": []
            }
        """.trimIndent()
        val tree = parser.parse(json)
        assertThat(tree.clickable).isFalse()
        assertThat(tree.enabled).isTrue()
        assertThat(tree.focused).isFalse()
        assertThat(tree.checked).isFalse()
        assertThat(tree.selected).isFalse()
    }

    // -------------------------------------------------------------------------
    // Array top-level (dumpLayout -i)
    // -------------------------------------------------------------------------

    @Test
    fun `array top-level input is wrapped under a synthetic root`() {
        val json = """
            [
              {
                "attributes": {
                  "type": "WindowScene",
                  "bounds": "[0,0][1320,2120]",
                  "id": "win1",
                  "key": "win1",
                  "text": "",
                  "description": "",
                  "clickable": "false",
                  "enabled": "true",
                  "focused": "false",
                  "checked": "false",
                  "selected": "false",
                  "scrollable": "false"
                },
                "children": []
              },
              {
                "attributes": {
                  "type": "WindowScene",
                  "bounds": "[0,0][1320,174]",
                  "id": "win2",
                  "key": "win2",
                  "text": "",
                  "description": "",
                  "clickable": "false",
                  "enabled": "true",
                  "focused": "false",
                  "checked": "false",
                  "selected": "false",
                  "scrollable": "false"
                },
                "children": []
              }
            ]
        """.trimIndent()

        val tree = parser.parse(json)
        // Synthetic root has no resource-id / text
        assertThat(tree.attributes["resource-id"]).isNull()
        // Two window children
        assertThat(tree.children).hasSize(2)
        assertThat(tree.children[0].attributes["resource-id"]).isEqualTo("win1")
        assertThat(tree.children[1].attributes["resource-id"]).isEqualTo("win2")
        assertThat(tree.children[0].attributes["class"]).isEqualTo("WindowScene")
    }

    // -------------------------------------------------------------------------
    // Attribute mapping: description → accessibilityText
    // -------------------------------------------------------------------------

    @Test
    fun `description is mapped to accessibilityText`() {
        val json = """
            {
              "attributes": {
                "type": "RelativeContainer",
                "bounds": "[72,201][660,751]",
                "id": "some_node",
                "key": "some_node",
                "text": "",
                "description": "单指双击即可执行",
                "clickable": "true",
                "enabled": "true",
                "focused": "false",
                "checked": "false",
                "selected": "false",
                "scrollable": "false"
              },
              "children": []
            }
        """.trimIndent()

        val tree = parser.parse(json)
        assertThat(tree.attributes["accessibilityText"]).isEqualTo("单指双击即可执行")
        assertThat(tree.attributes["resource-id"]).isEqualTo("some_node")
    }

    // -------------------------------------------------------------------------
    // Empty attribute values are excluded from the map
    // -------------------------------------------------------------------------

    @Test
    fun `empty string attribute values are not stored in the map`() {
        val json = """
            {
              "attributes": {
                "type": "",
                "bounds": "",
                "id": "",
                "key": "",
                "text": "",
                "description": "",
                "clickable": "",
                "enabled": "",
                "focused": "",
                "checked": "",
                "selected": "",
                "scrollable": ""
              },
              "children": []
            }
        """.trimIndent()

        val tree = parser.parse(json)
        assertThat(tree.attributes).isEmpty()
        assertThat(tree.clickable).isNull()
        assertThat(tree.enabled).isNull()
    }

    // -------------------------------------------------------------------------
    // Fallback: key is used when id is empty
    // -------------------------------------------------------------------------

    @Test
    fun `key is used as resource-id fallback when id is empty`() {
        val json = """
            {
              "attributes": {
                "type": "Stack",
                "bounds": "[0,0][100,100]",
                "id": "",
                "key": "my_key_fallback",
                "text": "",
                "description": "",
                "clickable": "false",
                "enabled": "true",
                "focused": "false",
                "checked": "false",
                "selected": "false",
                "scrollable": "false"
              },
              "children": []
            }
        """.trimIndent()

        val tree = parser.parse(json)
        assertThat(tree.attributes["resource-id"]).isEqualTo("my_key_fallback")
    }

    // -------------------------------------------------------------------------
    // Aggregate: finds all nodes in the tree
    // -------------------------------------------------------------------------

    @Test
    fun `aggregate returns all nodes in sample including nested`() {
        val json = this::class.java.getResource("/harmony/hierarchy-sample.json")!!.readText()
        val tree = parser.parse(json)
        val all = tree.aggregate()
        // Sample is a large hierarchy; should have many nodes
        assertThat(all.size).isGreaterThan(10)
        // All the 卓易通 text node should be present
        val textNodes = all.filter { it.attributes["text"] == "卓易通" }
        assertThat(textNodes).hasSize(1)
    }
}
