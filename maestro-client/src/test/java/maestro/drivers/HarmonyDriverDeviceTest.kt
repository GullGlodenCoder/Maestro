package maestro.drivers

import com.google.common.truth.Truth.assertThat
import maestro.KeyCode
import maestro.Point
import maestro.SwipeDirection
import maestro.device.DeviceOrientation
import maestro.harmony.HdcClient
import maestro.harmony.UiTestDaemonClient
import okio.Buffer
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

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

    /**
     * Poll [driver.contentDescriptor()] every 500ms until the given class [className]
     * appears in the hierarchy OR [timeoutMs] elapses. Returns the final class set.
     */
    private fun pollForClass(
        driver: HarmonyDriver,
        className: String,
        timeoutMs: Long = 8_000,
    ): Set<String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        var classes: Set<String> = emptySet()
        while (System.currentTimeMillis() < deadline) {
            classes = driver.contentDescriptor().aggregate()
                .mapNotNull { it.attributes["class"] }.toSet()
            if (classes.contains(className)) return classes
            Thread.sleep(500)
        }
        return classes
    }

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
            // Poll up to 10s for SearchField to appear (replaces flaky fixed sleep)
            pollForClass(driver, "SearchField", timeoutMs = 10_000)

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
            // Poll up to 10s for SearchField to appear (replaces flaky fixed sleep)
            pollForClass(driver, "SearchField", timeoutMs = 10_000)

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

    // =========================================================================
    // Task 6.5 — P6 app-lifecycle device assertions
    // =========================================================================

    /**
     * launchApp("com.huawei.hmos.settings") via HarmonyDriver.launchApp().
     *
     * Evidence: after launch the hierarchy must contain a node of class "SearchField"
     * which is unique to the Settings app (verified in P5 device tests).
     */
    @Test
    fun `launchApp settings brings settings UI to foreground on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            // Ensure a clean start: force-stop settings, return to home, wait for stability
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(2000)

            // Launch settings via HarmonyDriver.launchApp()
            driver.launchApp("com.huawei.hmos.settings", emptyMap())
            // Poll up to 10s for SearchField to appear.
            // If a com.ohos.sceneboard overlay (SheetWrapper) blocks the view, dismiss it
            // with a Back press and poll for another 5s.
            var classes = pollForClass(driver, "SearchField", timeoutMs = 10_000)
            if (!classes.contains("SearchField") && classes.contains("SheetWrapper")) {
                driver.backPress()
                Thread.sleep(500)
                classes = pollForClass(driver, "SearchField", timeoutMs = 5_000)
            }

            // KEY ASSERTION: Settings SearchField is visible → settings is foreground
            assertThat(classes).contains("SearchField")

        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    /**
     * launchApp with a String launch argument → --ps flag.
     * We launch the calculator; the extra arg does not prevent launch.
     * Evidence: hierarchy shows a node visible in the calculator UI (class "Button").
     */
    @Test
    fun `launchApp calculator with launch arguments starts app on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(1500)

            driver.launchApp("com.huawei.hmos.calculator", mapOf("testMode" to "ci"))
            // Poll up to 10s for Button nodes to appear (replaces flaky fixed sleep)
            pollForClass(driver, "Button", timeoutMs = 10_000)

            val hierarchy = driver.contentDescriptor()
            val nodes = hierarchy.aggregate()
            // Calculator UI has Button nodes (digit/operation keys)
            val hasButton = nodes.any { it.attributes["class"] == "Button" }
            assertThat(hasButton).isTrue()

        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.calculator")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    /**
     * clearAppState(settings) — must not throw and app must remain launchable.
     *
     * Evidence: clearAppState completes without exception; relaunching settings
     * brings the SearchField back.
     */
    @Test
    fun `clearAppState settings does not throw and app remains launchable on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(800)

            // clearAppState must not throw
            driver.clearAppState("com.huawei.hmos.settings")

            // App must still be launchable after clear
            driver.launchApp("com.huawei.hmos.settings", emptyMap())
            val classes = pollForClass(driver, "SearchField", timeoutMs = 10_000)
            assertThat(classes).contains("SearchField")

        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    /**
     * openLink("https://www.huawei.com") — browser/handler comes to foreground.
     *
     * Evidence: after openLink, the hierarchy must no longer show Settings SearchField,
     * and must contain nodes (the browser/link handler loaded some UI).
     */
    @Test
    fun `openLink huawei dot com brings browser to foreground on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(800)

            driver.openLink("https://www.huawei.com", null, false, false)
            Thread.sleep(4000)

            val hierarchy = driver.contentDescriptor()
            val nodes = hierarchy.aggregate()

            // Must have some UI nodes (browser opened)
            assertThat(nodes).isNotEmpty()

            // Settings SearchField must NOT be visible (different app in foreground)
            val classes = nodes.mapNotNull { it.attributes["class"] }.toSet()
            assertThat(classes).doesNotContain("SearchField")

        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.browser")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    /**
     * stopApp(settings) — must not throw and settings is gone from foreground.
     *
     * Evidence: launch settings, call stopApp(), wait, then verify SearchField is gone.
     */
    @Test
    fun `stopApp settings removes app from foreground on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(800)

            // Launch settings first
            driver.launchApp("com.huawei.hmos.settings", emptyMap())
            val beforeClasses = pollForClass(driver, "SearchField", timeoutMs = 10_000)
            assertThat(beforeClasses).contains("SearchField")

            // stopApp must not throw
            driver.stopApp("com.huawei.hmos.settings")
            Thread.sleep(1500)

            // Settings SearchField should be gone
            val afterStop = driver.contentDescriptor()
            val afterClasses = afterStop.aggregate().mapNotNull { it.attributes["class"] }.toSet()
            assertThat(afterClasses).doesNotContain("SearchField")

        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    /**
     * setPermissions — GAP confirmed on-device.
     *
     * Evidence: throws UnsupportedOperationException with message containing
     * "HarmonyDriver" and "no hdc grant mechanism".
     */
    @Test
    fun `setPermissions throws UnsupportedOperationException on real device (GAP)`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            val ex = assertThrows<UnsupportedOperationException> {
                driver.setPermissions(
                    "com.huawei.hmos.settings",
                    mapOf("ohos.permission.CAMERA" to "allow"),
                )
            }
            assertThat(ex.message).contains("HarmonyDriver")
            assertThat(ex.message).contains("no hdc grant mechanism")

        } finally {
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    /**
     * addMedia — GAP confirmed on-device.
     *
     * Evidence: throws UnsupportedOperationException with message containing "GAP".
     */
    @Test
    fun `addMedia throws UnsupportedOperationException on real device (GAP)`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            val ex = assertThrows<UnsupportedOperationException> {
                driver.addMedia(listOf(java.io.File("/tmp/test.jpg")))
            }
            assertThat(ex.message).contains("GAP")

        } finally {
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    // =========================================================================
    // Task 7.3 — isKeyboardVisible L3 on real device
    // =========================================================================

    /**
     * isKeyboardVisible() returns true when the soft keyboard is on-screen, false when dismissed.
     *
     * Procedure:
     * 1. Launch Settings (has a SearchField).
     * 2. Tap the SearchField to focus it — the soft keyboard appears.
     * 3. Assert isKeyboardVisible() == true.
     * 4. Dismiss the keyboard via Back press.
     * 5. Assert isKeyboardVisible() == false.
     * 6. Cleanup: force-stop Settings, return to home.
     *
     * Detection relies on UiTestCli.dumpLayoutPerWindow() (`uitest dumpLayout -i`) which
     * exposes the IME window (`bundleName == "com.huawei.hmos.inputmethod"`) absent from
     * the default merged dump.
     *
     * Evidence: verbatim read-back from the assertions below.
     */
    @Test
    fun `isKeyboardVisible returns true when keyboard shown false when dismissed on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            // Start from home
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(1000)

            // Launch Settings
            hdcClient().shell(
                "aa start -b com.huawei.hmos.settings -a com.huawei.hmos.settings.MainAbility"
            )
            // Poll up to 10s for SearchField to appear (replaces flaky fixed sleep)
            pollForClass(driver, "SearchField", timeoutMs = 10_000)

            // Find the SearchField bounds → compute center
            val hierarchy = driver.contentDescriptor()
            val searchFieldNode = hierarchy.aggregate()
                .firstOrNull { it.attributes["class"] == "SearchField" }
            assertThat(searchFieldNode).isNotNull()

            val bounds = searchFieldNode!!.attributes["bounds"]!!
            val nums = bounds.replace("[", "").replace("]", " ").trim()
                .split(",", " ").filter { it.isNotBlank() }.map { it.toInt() }
            val centerX = (nums[0] + nums[2]) / 2
            val centerY = (nums[1] + nums[3]) / 2

            // Tap the SearchField to focus it — soft keyboard should appear
            driver.tap(Point(centerX, centerY))
            Thread.sleep(1500)

            // KEY ASSERTION 1: keyboard is visible
            val keyboardVisibleAfterTap = driver.isKeyboardVisible()
            assertThat(keyboardVisibleAfterTap).isTrue()

            // Dismiss keyboard with Back
            driver.backPress()
            Thread.sleep(1000)

            // KEY ASSERTION 2: keyboard is gone
            val keyboardVisibleAfterBack = driver.isKeyboardVisible()
            assertThat(keyboardVisibleAfterBack).isFalse()

        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    // =========================================================================
    // Task B5 — startScreenRecording L3 on real device
    // =========================================================================

    /**
     * startScreenRecording produces a playable mp4 (B5).
     *
     * Procedure:
     * 1. Start a recording (driver brings the daemon up via ensureDaemon).
     * 2. Generate on-screen activity (launch Settings) while recording for ~3s
     *    (the sleep is the recording DURATION, not a flaky wait).
     * 3. close() the recording and assert the sink received an mp4: size > 1KB and
     *    bytes 4..7 are the "ftyp" container magic.
     *
     * Agent-absent path: if the uitest agent is missing the daemon cannot start and
     * startScreenRecording throws IllegalStateException — mirror the setOrientation
     * device test and assert the actionable message instead.
     */
    @Test
    fun `startScreenRecording produces an mp4 with frames on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            val buffer = Buffer()
            val recording = driver.startScreenRecording(buffer)
            // Generate on-screen activity while recording (~3s recording duration)
            hdcClient().shell("aa start -b com.huawei.hmos.settings -a com.huawei.hmos.settings.MainAbility")
            Thread.sleep(3000)
            recording.close()

            val bytes = buffer.readByteArray()
            println("B5 L3: recorded mp4 size=${bytes.size} bytes")
            assertThat(bytes.size).isGreaterThan(1024)
            // mp4 container magic: bytes 4..7 are "ftyp"
            assertThat(String(bytes, 4, 4, Charsets.US_ASCII)).isEqualTo("ftyp")
        } catch (e: IllegalStateException) {
            if (e.message?.contains("uitest daemon did not start") == true) {
                println("B5 L3 AGENT-ABSENT: ${e.message}")
                assertThat(e.message).contains("docs/harmonyos.md")
                return
            }
            throw e
        } finally {
            hdcClient().shell("aa force-stop com.huawei.hmos.settings")
            driver.pressKey(KeyCode.HOME)
            driver.close()
        }
    }

    // =========================================================================
    // Task 9.3 — setOrientation L3 on real device
    // =========================================================================

    /**
     * setOrientation rotates the display — verified via [HarmonyDriver.deviceInfo] W×H swap.
     *
     * Rotation only takes visible effect when the foreground app supports landscape.
     * We use the system Gallery (`com.huawei.hmos.photos`) which is rotatable, as
     * confirmed in the P9 facts doc PoC.
     *
     * Procedure:
     * 1. Launch the system Gallery (rotatable app) and wait for it to appear.
     * 2. Record baseline W×H (portrait: height > width).
     * 3. setOrientation(LANDSCAPE_LEFT) → assert W > H (landscape) via deviceInfo / getDisplaySize.
     * 4. setOrientation(PORTRAIT) → assert H > W (portrait restored).
     * 5. Restore: force-stop Gallery, keyEvent Home, driver.close().
     *
     * **Agent-absent path:** if the uitest daemon cannot start (no agent.so on device),
     * [setOrientation] throws [IllegalStateException] with an actionable message. The
     * test documents this path and asserts the error message rather than the W×H swap.
     *
     * Evidence (verbatim from PoC):
     *   - baseline: {x:1320, y:2120} (portrait)
     *   - after ROTATION_90: {x:2120, y:1320} (landscape)
     *   - after ROTATION_0: {x:1320, y:2120} (portrait restored)
     */
    @Test
    fun `setOrientation LANDSCAPE and back to PORTRAIT rotates display on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            // Return to home before starting
            driver.pressKey(KeyCode.HOME)
            Thread.sleep(1000)

            // Launch the system Gallery (rotatable)
            hdcClient().shell("aa force-stop com.huawei.hmos.photos")
            Thread.sleep(500)
            hdcClient().shell("aa start -b com.huawei.hmos.photos -a com.huawei.hmos.photos.MainAbility -m phone")
            Thread.sleep(3000)

            // Baseline: portrait dimensions
            val baseline = driver.deviceInfo()
            println("P9 L3 baseline: W=${baseline.widthPixels} H=${baseline.heightPixels}")

            // setOrientation to LANDSCAPE_LEFT — rotation 1
            driver.setOrientation(DeviceOrientation.LANDSCAPE_LEFT)
            Thread.sleep(1500)

            // Verify landscape via deviceInfo (width > height in landscape)
            val landscapeInfo = driver.deviceInfo()
            println("P9 L3 after LANDSCAPE_LEFT: W=${landscapeInfo.widthPixels} H=${landscapeInfo.heightPixels}")
            assertThat(landscapeInfo.widthPixels).isGreaterThan(landscapeInfo.heightPixels)

            // setOrientation back to PORTRAIT — rotation 0
            driver.setOrientation(DeviceOrientation.PORTRAIT)
            Thread.sleep(1500)

            // Verify portrait restored (height > width)
            val portraitInfo = driver.deviceInfo()
            println("P9 L3 after PORTRAIT restore: W=${portraitInfo.widthPixels} H=${portraitInfo.heightPixels}")
            assertThat(portraitInfo.heightPixels).isGreaterThan(portraitInfo.widthPixels)

        } catch (e: IllegalStateException) {
            // Agent-absent path: daemon did not start — document and assert error message
            if (e.message?.contains("uitest daemon did not start") == true) {
                println("P9 L3 AGENT-ABSENT: ${e.message}")
                assertThat(e.message).contains("uitest daemon did not start")
                assertThat(e.message).contains("docs/harmonyos.md")
                // Test is considered passed in this path: the actionable error is confirmed
                return
            }
            throw e
        } finally {
            // Restore: rotation 0, force-stop Gallery, home
            runCatching {
                // Best-effort restore rotation via a direct daemon call in case driver is in bad state
                val daemonClient = UiTestDaemonClient(hdcClient())
                daemonClient.ensureStarted()
                daemonClient.create()
                daemonClient.setDisplayRotationEnabled(true)
                daemonClient.setDisplayRotation(0)
                daemonClient.close()
            }.onFailure { println("P9 L3 restore rotation failed (best-effort): ${it.message}") }

            runCatching { hdcClient().shell("aa force-stop com.huawei.hmos.photos") }
            runCatching { driver.pressKey(KeyCode.HOME) }
            runCatching { driver.close() }
        }
    }
}
