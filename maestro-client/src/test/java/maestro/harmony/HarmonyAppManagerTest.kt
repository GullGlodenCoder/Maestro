package maestro.harmony

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * L2 (command-contract) tests for [HarmonyAppManager].
 *
 * Uses a fake [ProcessRunner] — no real device required.
 *
 * Fixture files (under test/resources/harmony/):
 *   bm-dump-calculator.json — calculator app: short ability name in abilityInfos
 *   bm-dump-settings.json  — settings app: fully-qualified ability name in abilityInfos
 *
 * Task 6.1
 */
class HarmonyAppManagerTest {

    private val SERIAL = "TEST_APPMANAGER_001"

    /** Build a fake HdcClient that returns [stdout] for any shell call. */
    private fun fakeHdc(stdout: String): HdcClient =
        HdcClient(SERIAL) { ProcessResult(0, stdout, "") }

    /** Load a JSON fixture from test/resources/harmony/<name>. */
    private fun fixture(name: String): String =
        this::class.java.getResource("/harmony/$name")!!.readText()

    /** Wrap fixture JSON in a bm-dump-style prefix (e.g. "com.example:\n{...}"). */
    private fun wrapWithPrefix(bundle: String, json: String): String =
        "$bundle:\n$json"

    // -------------------------------------------------------------------------
    // resolveMainAbility — calculator (short ability name in abilityInfos)
    // -------------------------------------------------------------------------

    @Test
    fun `resolveMainAbility extracts short ability name for calculator`() {
        val raw = wrapWithPrefix("com.huawei.hmos.calculator", fixture("bm-dump-calculator.json"))
        val manager = HarmonyAppManager(fakeHdc(raw))

        val info = manager.resolveMainAbility("com.huawei.hmos.calculator")

        assertThat(info.bundle).isEqualTo("com.huawei.hmos.calculator")
        assertThat(info.ability).isEqualTo("CalculatorAbility")
        assertThat(info.module).isEqualTo("phone")
    }

    // -------------------------------------------------------------------------
    // resolveMainAbility — settings (fully-qualified ability name in abilityInfos)
    // -------------------------------------------------------------------------

    @Test
    fun `resolveMainAbility extracts fully-qualified ability name for settings`() {
        val raw = wrapWithPrefix("com.huawei.hmos.settings", fixture("bm-dump-settings.json"))
        val manager = HarmonyAppManager(fakeHdc(raw))

        val info = manager.resolveMainAbility("com.huawei.hmos.settings")

        assertThat(info.bundle).isEqualTo("com.huawei.hmos.settings")
        assertThat(info.ability).isEqualTo("com.huawei.hmos.settings.MainAbility")
        assertThat(info.module).isEqualTo("phone_settings")
    }

    // -------------------------------------------------------------------------
    // Caching: second call must NOT issue a second shell command
    // -------------------------------------------------------------------------

    @Test
    fun `resolveMainAbility caches result and does not re-invoke hdc shell`() {
        var callCount = 0
        val raw = wrapWithPrefix("com.huawei.hmos.calculator", fixture("bm-dump-calculator.json"))
        val hdc = HdcClient(SERIAL) { ProcessResult(0, raw, "").also { callCount++ } }
        val manager = HarmonyAppManager(hdc)

        manager.resolveMainAbility("com.huawei.hmos.calculator")
        manager.resolveMainAbility("com.huawei.hmos.calculator")

        assertThat(callCount).isEqualTo(1)
    }

    // -------------------------------------------------------------------------
    // Fallback: no abilityInfos in JSON → falls back to stripping bundle prefix
    // -------------------------------------------------------------------------

    @Test
    fun `resolveMainAbility falls back to stripping bundle prefix when abilityInfos absent`() {
        val json = """
            {
                "name": "com.example.myapp",
                "mainEntry": "entry",
                "entryModuleName": "entry",
                "hapModuleInfos": [
                    {
                        "moduleName": "entry",
                        "mainAbility": "com.example.myapp.MyMainAbility",
                        "moduleType": 1
                    }
                ]
            }
        """.trimIndent()
        val raw = "com.example.myapp:\n$json"
        val manager = HarmonyAppManager(fakeHdc(raw))

        val info = manager.resolveMainAbility("com.example.myapp")

        assertThat(info.ability).isEqualTo("MyMainAbility")
        assertThat(info.module).isEqualTo("entry")
    }

    // -------------------------------------------------------------------------
    // Error cases
    // -------------------------------------------------------------------------

    @Test
    fun `resolveMainAbility throws IllegalArgumentException when JSON is malformed`() {
        val raw = "com.example:\nnot-valid-json"
        val manager = HarmonyAppManager(fakeHdc(raw))

        assertThrows<IllegalArgumentException> {
            manager.resolveMainAbility("com.example")
        }
    }

    @Test
    fun `resolveMainAbility throws IllegalArgumentException when hapModuleInfos is missing`() {
        val json = """
            {
                "name": "com.example.myapp",
                "mainEntry": "entry",
                "entryModuleName": "entry"
            }
        """.trimIndent()
        val manager = HarmonyAppManager(fakeHdc("com.example.myapp:\n$json"))

        assertThrows<IllegalArgumentException> {
            manager.resolveMainAbility("com.example.myapp")
        }
    }

    @Test
    fun `resolveMainAbility throws IllegalArgumentException when entry module not found`() {
        val json = """
            {
                "name": "com.example.myapp",
                "mainEntry": "entry",
                "entryModuleName": "entry",
                "hapModuleInfos": [
                    {
                        "moduleName": "other",
                        "mainAbility": "SomeAbility",
                        "moduleType": 2
                    }
                ]
            }
        """.trimIndent()
        val manager = HarmonyAppManager(fakeHdc("com.example.myapp:\n$json"))

        assertThrows<IllegalArgumentException> {
            manager.resolveMainAbility("com.example.myapp")
        }
    }

    @Test
    fun `resolveMainAbility handles JSON with no prefix line`() {
        // Some implementations might not prefix — still parse if JSON starts at index 0
        val json = """
            {
                "name": "com.example.myapp",
                "mainEntry": "main",
                "entryModuleName": "main",
                "hapModuleInfos": [
                    {
                        "moduleName": "main",
                        "mainAbility": "com.example.myapp.Main",
                        "moduleType": 1,
                        "abilityInfos": [
                            {"name": "Main", "bundleName": "com.example.myapp"}
                        ]
                    }
                ]
            }
        """.trimIndent()
        val manager = HarmonyAppManager(fakeHdc(json))

        val info = manager.resolveMainAbility("com.example.myapp")

        assertThat(info.ability).isEqualTo("Main")
        assertThat(info.module).isEqualTo("main")
    }
}
