package maestro.drivers

import com.google.common.truth.Truth.assertThat
import maestro.KeyCode
import maestro.Point
import maestro.SwipeDirection
import maestro.harmony.HdcClient
import okio.Buffer
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/**
 * On-device smoke tests for HarmonyDriver (P3 + P5).
 *
 * Tagged `harmony-device` so default CI skips them.
 * Requires device `56T0225315000402` to be connected via USB.
 *
 * ALL tests restore the device to the home screen (keyEvent Home) at the end.
 * No user data is modified — tests open apps we control (Settings) and force-stop
 * them afterward.
 *
 * ## Attribute key note:
 * HarmonyHierarchyParser maps the device JSON `"type"` field to `attributes["class"]`
 * (consistent with Maestro's Android convention). BundleName is NOT exposed in the
 * parsed attributes; we detect apps by their unique UI elements instead:
 *   - Settings:     has class == "SearchField" with hint "搜索设置项"
 *   - Home screen:  has NO SearchField; has clock / date widgets
 *
 * Tasks 3.4 (read-only) + 5.7 (write/interaction assertion)
 */
@Tag("harmony-device")
class HarmonyDriverDeviceTest {

    private val DEVICE_SERIAL = "56T0225315000402"

    private fun buildRealDriver(): HarmonyDriver {
        val hdc = HdcClient(DEVICE_SERIAL)
        return HarmonyDriver(hdc = hdc)
    }

    private fun hdcClient() = HdcClient(DEVICE_SERIAL)

    // =========================================================================
    // Task 3.4 — READ-ONLY smoke tests (P3)
    // =========================================================================

    @Test
    fun `contentDescriptor returns non-empty tree with bounds on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            val tree = driver.contentDescriptor(excludeKeyboardElements = false)
            val allNodes = tree.aggregate()

            assertThat(allNodes).isNotEmpty()

            val nodesWithBounds = allNodes.filter { node ->
                node.attributes["bounds"]?.isNotBlank() == true
            }
            assertThat(nodesWithBounds).isNotEmpty()
        } finally {
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    @Test
    fun `deviceInfo returns positive dimensions on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            val info = driver.deviceInfo()

            assertThat(info.widthPixels).isGreaterThan(0)
            assertThat(info.heightPixels).isGreaterThan(0)
            assertThat(info.widthGrid).isGreaterThan(0)
            assertThat(info.heightGrid).isGreaterThan(0)
        } finally {
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    @Test
    fun `takeScreenshot writes PNG magic bytes on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            val buffer = Buffer()
            driver.takeScreenshot(buffer, compressed = false)

            val bytes = buffer.readByteArray()
            assertThat(bytes.size).isGreaterThan(4)

            // PNG magic bytes: 0x89 0x50 0x4E 0x47
            assertThat(bytes[0]).isEqualTo(0x89.toByte())
            assertThat(bytes[1]).isEqualTo(0x50.toByte())
            assertThat(bytes[2]).isEqualTo(0x4E.toByte())
            assertThat(bytes[3]).isEqualTo(0x47.toByte())
        } finally {
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    // =========================================================================
    // Task 5.7 — WRITE/interaction assertion tests (P5)
    // =========================================================================

    /**
     * backPress() + pressKey(HOME) — verifies hierarchy changes when navigating
     * to Settings and back.
     *
     * Detection logic (no bundleName in parsed attrs):
     *   - Settings visible:  hierarchy contains class == "SearchField" node
     *   - Home screen:       hierarchy contains NO class == "SearchField" node
     */
    @Test
    fun `backPress and pressKey HOME return to launcher on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            // Ensure starting from home — no SearchField on home screen
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(1000)

            val homeHierarchy = driver.contentDescriptor()
            val homeClasses = homeHierarchy.aggregate().mapNotNull { it.attributes["class"] }.toSet()
            assertThat(homeClasses).doesNotContain("SearchField")

            // Open Settings app via shell
            hdcClient().shell("aa start -b com.huawei.hmos.settings -a com.huawei.hmos.settings.MainAbility")
            Thread.sleep(3000)

            // Settings should now be visible — SearchField is its unique element
            val settingsHierarchy = driver.contentDescriptor()
            val settingsClasses = settingsHierarchy.aggregate()
                .mapNotNull { it.attributes["class"] }.toSet()
            assertThat(settingsClasses).contains("SearchField")

            // pressKey HOME — returns to launcher (no SearchField)
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(1200)

            val launcherHierarchy = driver.contentDescriptor()
            val launcherClasses = launcherHierarchy.aggregate()
                .mapNotNull { it.attributes["class"] }.toSet()
            assertThat(launcherClasses).doesNotContain("SearchField")

        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    /**
     * swipe(LEFT) on the launcher — the home screen page changes, meaning visible
     * nodes differ from the pre-swipe state. We verify by collecting the set of
     * non-blank text strings before and after the swipe and asserting they differ.
     *
     * Device-specific observation (verified manually):
     *   Pre-swipe page: 视频, 音乐, 小艺建议, 主题, 图库, 设置, …
     *   Post-swipe page: 阅读, 钱包, 游戏中心, 华为商城, 小艺, 畅连, …
     */
    @Test
    fun `swipe LEFT on launcher changes visible nodes on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            // Start from home page 1
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(1000)

            // First, swipe right to ensure we're on leftmost page
            driver.swipe(SwipeDirection.RIGHT, 600)
            Thread.sleep(800)
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(800)

            // Capture pre-swipe text nodes
            val preSwiperTexts = driver.contentDescriptor().aggregate()
                .mapNotNull { it.attributes["text"]?.takeIf { t -> t.isNotBlank() } }
                .toSet()

            // Swipe LEFT — navigates to next launcher page
            driver.swipe(SwipeDirection.LEFT, 600)
            Thread.sleep(1200)

            // Capture post-swipe text nodes
            val postSwipeTexts = driver.contentDescriptor().aggregate()
                .mapNotNull { it.attributes["text"]?.takeIf { t -> t.isNotBlank() } }
                .toSet()

            // The two sets must differ (page changed — different app names visible)
            assertThat(preSwiperTexts).isNotEqualTo(postSwipeTexts)

        } finally {
            // Swipe RIGHT to restore the original page
            driver.swipe(SwipeDirection.RIGHT, 600)
            Thread.sleep(600)
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    /**
     * inputText round-trip proving shell escaping works (P5 I3 fix).
     *
     * Steps:
     * 1. Open Settings app (has a SearchField of class "SearchField").
     * 2. Find the SearchField bounds → compute center point.
     * 3. tap(center) to focus the SearchField.
     * 4. inputText("hello world") — space requires single-quote escaping.
     * 5. Read back: SearchField text attribute must equal "hello world".
     * 6. eraseText(5) — sends 5 × keyEvent 2055 (BACKSPACE).
     * 7. Read back: text must be "hello " (shortened by 5 chars).
     * 8. Force-stop Settings + Home.
     *
     * Pre-flight evidence (manual verification):
     *   hdc shell "uitest uiInput text 'hello world'" → No Error
     *   SearchField.text == "hello world"
     *   After 5 × keyEvent 2055: SearchField.text == "hello "
     */
    @Test
    fun `inputText hello world round-trip proves shell escaping on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(500)

            // Open Settings
            hdcClient().shell("aa start -b com.huawei.hmos.settings -a com.huawei.hmos.settings.MainAbility")
            Thread.sleep(3000)

            // Find the SearchField node
            val hierarchy = driver.contentDescriptor()
            val searchFieldNode = hierarchy.aggregate()
                .firstOrNull { it.attributes["class"] == "SearchField" }
            assertThat(searchFieldNode).isNotNull()

            val bounds = searchFieldNode!!.attributes["bounds"]!!
            // Parse "[x1,y1][x2,y2]" → center
            val nums = bounds.replace("[", "").replace("]", " ").trim().split(",", " ")
                .filter { it.isNotBlank() }.map { it.toInt() }
            val centerX = (nums[0] + nums[2]) / 2
            val centerY = (nums[1] + nums[3]) / 2

            // Tap to focus the SearchField
            driver.tap(Point(centerX, centerY))
            Thread.sleep(800)

            // Type "hello world" (the space is protected by shell-quoting in UiTestCli.uiInputTextFocused)
            driver.inputText("hello world")
            Thread.sleep(500)

            // Read back — SearchField must contain "hello world"
            val afterInput = driver.contentDescriptor()
            val searchFieldAfterInput = afterInput.aggregate()
                .firstOrNull { it.attributes["class"] == "SearchField" }
            assertThat(searchFieldAfterInput).isNotNull()
            val textAfterInput = searchFieldAfterInput!!.attributes["text"]

            // KEY ASSERTION: the text including the space was preserved intact
            assertThat(textAfterInput).isEqualTo("hello world")

            // Erase 5 characters (sends 5 × keyEvent 2055 / BACKSPACE)
            // "hello world" = 11 chars; erasing 5 → "hello " (6 chars)
            driver.eraseText(5)
            Thread.sleep(500)

            val afterErase = driver.contentDescriptor()
            val searchFieldAfterErase = afterErase.aggregate()
                .firstOrNull { it.attributes["class"] == "SearchField" }
            assertThat(searchFieldAfterErase).isNotNull()
            val textAfterErase = searchFieldAfterErase!!.attributes["text"]

            // KEY ASSERTION: exactly 5 chars erased from the right
            assertThat(textAfterErase).isEqualTo("hello ")

        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }
}
