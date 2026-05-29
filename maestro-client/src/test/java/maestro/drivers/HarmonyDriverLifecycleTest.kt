package maestro.drivers

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import maestro.device.Device
import maestro.harmony.AbilityInfo
import maestro.harmony.HarmonyAppManager
import maestro.harmony.HdcClient
import maestro.harmony.ProcessResult
import maestro.harmony.UiTestCli
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

/**
 * L2 (command-contract) tests for HarmonyDriver P6 app-lifecycle methods:
 *   launchApp, stopApp, killApp, clearAppState, openLink, hideKeyboard,
 *   setPermissions (GAP), addMedia (GAP).
 *
 * Uses MockK to assert exact shell commands without a real device.
 *
 * Tasks 6.2, 6.3, 6.4
 */
class HarmonyDriverLifecycleTest {

    private val SERIAL = "TEST_LIFECYCLE_001"

    private lateinit var hdc: HdcClient
    private lateinit var uiTest: UiTestCli
    private lateinit var appManager: HarmonyAppManager
    private lateinit var driver: HarmonyDriver

    /** Ability stub for the default test bundle. */
    private val CALC_ABILITY = AbilityInfo(
        bundle = "com.huawei.hmos.calculator",
        ability = "CalculatorAbility",
        module = "phone",
    )

    private val SETTINGS_ABILITY = AbilityInfo(
        bundle = "com.huawei.hmos.settings",
        ability = "com.huawei.hmos.settings.MainAbility",
        module = "phone_settings",
    )

    @BeforeEach
    fun setUp() {
        hdc = mockk(relaxed = true)
        every { hdc.serial } returns SERIAL

        uiTest = mockk(relaxed = true)
        appManager = mockk(relaxed = true)

        every { appManager.resolveMainAbility("com.huawei.hmos.calculator") } returns CALC_ABILITY
        every { appManager.resolveMainAbility("com.huawei.hmos.settings") } returns SETTINGS_ABILITY

        driver = HarmonyDriver(
            hdc = hdc,
            uiTest = uiTest,
            listTargetsFn = { listOf(SERIAL to Device.DeviceType.REAL) },
            appManager = appManager,
        )
        driver.open()
    }

    // =========================================================================
    // Task 6.2 — launchApp
    // =========================================================================

    @Test
    fun `launchApp with no arguments emits correct aa start command`() {
        driver.launchApp("com.huawei.hmos.calculator", emptyMap())

        verify(exactly = 1) {
            hdc.shell(
                "aa start -b 'com.huawei.hmos.calculator' -a 'CalculatorAbility' -m 'phone'"
            )
        }
    }

    @Test
    fun `launchApp with settings bundle emits fully-qualified ability name`() {
        driver.launchApp("com.huawei.hmos.settings", emptyMap())

        verify(exactly = 1) {
            hdc.shell(
                "aa start -b 'com.huawei.hmos.settings' " +
                    "-a 'com.huawei.hmos.settings.MainAbility' -m 'phone_settings'"
            )
        }
    }

    @Test
    fun `launchApp with String argument appends --ps flag`() {
        driver.launchApp("com.huawei.hmos.calculator", mapOf("env" to "staging"))

        verify(exactly = 1) {
            hdc.shell(
                "aa start -b 'com.huawei.hmos.calculator' -a 'CalculatorAbility' -m 'phone'" +
                    " --ps 'env' 'staging'"
            )
        }
    }

    @Test
    fun `launchApp with String argument value containing spaces is shell-quoted`() {
        driver.launchApp("com.huawei.hmos.calculator", mapOf("label" to "hello world"))

        verify(exactly = 1) {
            hdc.shell(
                "aa start -b 'com.huawei.hmos.calculator' -a 'CalculatorAbility' -m 'phone'" +
                    " --ps 'label' 'hello world'"
            )
        }
    }

    @Test
    fun `launchApp with Int argument appends --pi flag`() {
        driver.launchApp("com.huawei.hmos.calculator", mapOf("timeout" to 30))

        verify(exactly = 1) {
            hdc.shell(
                "aa start -b 'com.huawei.hmos.calculator' -a 'CalculatorAbility' -m 'phone'" +
                    " --pi 'timeout' 30"
            )
        }
    }

    @Test
    fun `launchApp with Long argument appends --pi flag`() {
        driver.launchApp("com.huawei.hmos.calculator", mapOf("timestamp" to 1700000000L))

        verify(exactly = 1) {
            hdc.shell(
                "aa start -b 'com.huawei.hmos.calculator' -a 'CalculatorAbility' -m 'phone'" +
                    " --pi 'timestamp' 1700000000"
            )
        }
    }

    @Test
    fun `launchApp with Boolean true argument appends --pb flag`() {
        driver.launchApp("com.huawei.hmos.calculator", mapOf("debug" to true))

        verify(exactly = 1) {
            hdc.shell(
                "aa start -b 'com.huawei.hmos.calculator' -a 'CalculatorAbility' -m 'phone'" +
                    " --pb 'debug' true"
            )
        }
    }

    @Test
    fun `launchApp with Boolean false argument appends --pb flag`() {
        driver.launchApp("com.huawei.hmos.calculator", mapOf("verbose" to false))

        verify(exactly = 1) {
            hdc.shell(
                "aa start -b 'com.huawei.hmos.calculator' -a 'CalculatorAbility' -m 'phone'" +
                    " --pb 'verbose' false"
            )
        }
    }

    @Test
    fun `launchApp with mixed argument types appends correct flags`() {
        driver.launchApp(
            "com.huawei.hmos.calculator",
            mapOf("name" to "test", "count" to 5, "flag" to true),
        )

        // Verify the command contains all three flag types (quoted)
        verify(exactly = 1) {
            hdc.shell(match { cmd ->
                cmd.startsWith("aa start -b 'com.huawei.hmos.calculator' -a 'CalculatorAbility' -m 'phone'") &&
                    cmd.contains("--ps 'name' 'test'") &&
                    cmd.contains("--pi 'count' 5") &&
                    cmd.contains("--pb 'flag' true")
            })
        }
    }

    @Test
    fun `launchApp delegates to appManager to resolve ability info`() {
        driver.launchApp("com.huawei.hmos.calculator", emptyMap())

        verify(exactly = 1) { appManager.resolveMainAbility("com.huawei.hmos.calculator") }
    }

    // =========================================================================
    // Task 6.2 — stopApp
    // =========================================================================

    @Test
    fun `stopApp emits aa force-stop command`() {
        driver.stopApp("com.huawei.hmos.calculator")

        verify(exactly = 1) { hdc.shell("aa force-stop 'com.huawei.hmos.calculator'") }
    }

    @Test
    fun `stopApp uses exact bundle name`() {
        driver.stopApp("com.example.myapp")

        verify(exactly = 1) { hdc.shell("aa force-stop 'com.example.myapp'") }
    }

    // =========================================================================
    // Task 6.2 — killApp
    // =========================================================================

    @Test
    fun `killApp emits aa force-stop command`() {
        driver.killApp("com.huawei.hmos.calculator")

        verify(exactly = 1) { hdc.shell("aa force-stop 'com.huawei.hmos.calculator'") }
    }

    @Test
    fun `killApp uses exact bundle name`() {
        driver.killApp("com.example.myapp")

        verify(exactly = 1) { hdc.shell("aa force-stop 'com.example.myapp'") }
    }

    // =========================================================================
    // Task 6.3 — clearAppState
    // =========================================================================

    @Test
    fun `clearAppState runs bm clean -d then -c`() {
        driver.clearAppState("com.huawei.hmos.calculator")

        verifyOrder {
            hdc.shell("bm clean -n 'com.huawei.hmos.calculator' -d")
            hdc.shell("bm clean -n 'com.huawei.hmos.calculator' -c")
        }
    }

    @Test
    fun `clearAppState issues exactly two shell calls`() {
        driver.clearAppState("com.huawei.hmos.calculator")

        verify(exactly = 2) { hdc.shell(any()) }
    }

    // =========================================================================
    // Task 6.3 — openLink
    // =========================================================================

    @Test
    fun `openLink emits aa start -U with the URI shell-quoted`() {
        driver.openLink("https://www.huawei.com", null, false, false)

        verify(exactly = 1) { hdc.shell("aa start -U 'https://www.huawei.com'") }
    }

    @Test
    fun `openLink with appId still only uses URI shell-quoted`() {
        driver.openLink("https://example.com/path", "com.example.app", true, false)

        verify(exactly = 1) { hdc.shell("aa start -U 'https://example.com/path'") }
    }

    @Test
    fun `openLink with custom scheme URI shell-quoted`() {
        driver.openLink("myapp://dashboard", null, false, false)

        verify(exactly = 1) { hdc.shell("aa start -U 'myapp://dashboard'") }
    }

    @Test
    fun `openLink with query-parameter URL is shell-quoted to prevent word-splitting`() {
        // URL containing ?, &, ; would be re-parsed by the device shell without quoting
        driver.openLink("https://x.com/?a=1&b=2", null, false, false)

        verify(exactly = 1) { hdc.shell("aa start -U 'https://x.com/?a=1&b=2'") }
    }

    // =========================================================================
    // Task 6.3 — hideKeyboard
    // =========================================================================

    @Test
    fun `hideKeyboard delegates to uiInputKey Back`() {
        driver.hideKeyboard()

        verify(exactly = 1) { uiTest.uiInputKey("Back") }
    }

    @Test
    fun `hideKeyboard does not invoke hdc shell directly`() {
        driver.hideKeyboard()

        verify(exactly = 0) { hdc.shell(any()) }
    }

    // =========================================================================
    // Task 6.4 — setPermissions (GAP)
    // =========================================================================

    @Test
    fun `setPermissions with non-empty map throws UnsupportedOperationException`() {
        assertThrows<UnsupportedOperationException> {
            driver.setPermissions("com.example.app", mapOf("camera" to "allow"))
        }
    }

    @Test
    fun `setPermissions exception message mentions HarmonyDriver`() {
        val ex = assertThrows<UnsupportedOperationException> {
            driver.setPermissions("com.example.app", mapOf("camera" to "allow"))
        }
        assertThat(ex.message).contains("HarmonyDriver")
    }

    @Test
    fun `setPermissions exception message mentions no hdc grant mechanism`() {
        val ex = assertThrows<UnsupportedOperationException> {
            driver.setPermissions("com.example.app", mapOf("camera" to "allow"))
        }
        assertThat(ex.message).contains("no hdc grant mechanism")
    }

    @Test
    fun `setPermissions with empty map is a no-op and does not throw`() {
        // permissions: {} in a flow file must not throw — it signals "skip grant step"
        driver.setPermissions("com.example.app", emptyMap())
    }

    // =========================================================================
    // Task 6.4 — addMedia (GAP)
    // =========================================================================

    @Test
    fun `addMedia throws UnsupportedOperationException`() {
        assertThrows<UnsupportedOperationException> {
            driver.addMedia(listOf(File("/tmp/photo.jpg")))
        }
    }

    @Test
    fun `addMedia exception message mentions HarmonyDriver`() {
        val ex = assertThrows<UnsupportedOperationException> {
            driver.addMedia(emptyList())
        }
        assertThat(ex.message).contains("HarmonyDriver")
    }

    @Test
    fun `addMedia exception message mentions GAP`() {
        val ex = assertThrows<UnsupportedOperationException> {
            driver.addMedia(emptyList())
        }
        assertThat(ex.message).contains("GAP")
    }
}
