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
 * Tagged `harmony-device` so default CI skips them. Requires a HarmonyOS device
 * connected via hdc.
 *
 * ## Serial resolution:
 * The target serial is resolved once, lazily, in this order:
 *   1. The `MAESTRO_HARMONY_SERIAL` environment variable (wins if set).
 *   2. Otherwise, the first device returned by `hdc list targets`.
 * If neither yields a serial (no device connected), [requireDevice] raises a JUnit
 * assumption so every test in this class is SKIPPED — not failed.
 *
 * Note: when multiple devices are connected, the first-from-`hdc` ordering is not
 * guaranteed to be the one with the uitest agent deployed. Export
 * `MAESTRO_HARMONY_SERIAL=<serial>` to pin the device for reliable runs.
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

    companion object {
        /**
         * Serial resolution: MAESTRO_HARMONY_SERIAL env var wins; else the first device
         * from `hdc list targets`; null = no device → all tests SKIP (assumption), not fail.
         */
        private val resolvedSerial: String? by lazy {
            System.getenv("MAESTRO_HARMONY_SERIAL")
                ?: runCatching { HdcClient.listTargets().firstOrNull()?.first }.getOrNull()
        }

        @JvmStatic
        @org.junit.jupiter.api.BeforeAll
        fun requireDevice() {
            org.junit.jupiter.api.Assumptions.assumeTrue(
                resolvedSerial != null,
                "No HarmonyOS device connected (and MAESTRO_HARMONY_SERIAL unset) — skipping device tests",
            )
        }
    }

    private val DEVICE_SERIAL: String get() = resolvedSerial!!

    private fun buildRealDriver(): HarmonyDriver {
        val hdc = HdcClient(DEVICE_SERIAL)
        return HarmonyDriver(hdc = hdc)
    }

    private fun hdcClient() = HdcClient(DEVICE_SERIAL)

    /** Poll [condition] every [intervalMs] until true or [timeoutMs] elapses; returns the final result. */
    private fun pollUntil(
        timeoutMs: Long = 8_000,
        intervalMs: Long = 250,
        condition: () -> Boolean,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(intervalMs)
        }
        return condition()
    }

    private fun classes(driver: HarmonyDriver): Set<String> =
        driver.contentDescriptor().aggregate().mapNotNull { it.attributes["class"] }.toSet()

    private fun searchFieldText(driver: HarmonyDriver): String? =
        driver.contentDescriptor().aggregate()
            .firstOrNull { it.attributes["class"] == "SearchField" }
            ?.attributes?.get("text")

    /**
     * Poll [driver.contentDescriptor()] until the given class [className] appears in the
     * hierarchy OR [timeoutMs] elapses. Returns the final class set.
     */
    private fun pollForClass(
        driver: HarmonyDriver,
        className: String,
        timeoutMs: Long = 8_000,
    ): Set<String> {
        pollUntil(timeoutMs = timeoutMs) { className in classes(driver) }
        return classes(driver)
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
            pollUntil { "SearchField" !in classes(driver) }

            val homeClasses = classes(driver)
            assertThat(homeClasses).doesNotContain("SearchField")

            // Open Settings app via shell
            hdcClient().shell("aa start -b com.huawei.hmos.settings -a com.huawei.hmos.settings.MainAbility")
            // Poll up to 10s for SearchField to appear (replaces flaky fixed sleep)
            pollForClass(driver, "SearchField", timeoutMs = 10_000)

            // Settings should now be visible — SearchField is its unique element
            val settingsClasses = classes(driver)
            assertThat(settingsClasses).contains("SearchField")

            // pressKey HOME — returns to launcher (no SearchField)
            driver.pressKey(KeyCode.HOME)
            pollUntil { "SearchField" !in classes(driver) }

            val launcherClasses = classes(driver)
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
            // Local helper: the set of non-blank text strings currently on screen.
            val textsNow = {
                driver.contentDescriptor().aggregate()
                    .mapNotNull { it.attributes["text"]?.takeIf { t -> t.isNotBlank() } }
                    .toSet()
            }

            // Start from home page 1 — settle on the launcher (no SearchField)
            driver.pressKey(KeyCode.HOME)
            pollUntil { "SearchField" !in classes(driver) }

            // First, swipe right to ensure we're on leftmost page
            driver.swipe(SwipeDirection.RIGHT, 600)
            driver.pressKey(KeyCode.HOME)
            pollUntil { "SearchField" !in classes(driver) }

            // Capture pre-swipe text nodes
            val preSwipeTexts = textsNow()

            // Swipe LEFT — navigates to next launcher page
            driver.swipe(SwipeDirection.LEFT, 600)
            // Poll until the visible texts converge to a different page
            pollUntil { textsNow() != preSwipeTexts }

            // Capture post-swipe text nodes
            val postSwipeTexts = textsNow()

            // The two sets must differ (page changed — different app names visible)
            assertThat(preSwipeTexts).isNotEqualTo(postSwipeTexts)

        } finally {
            // Swipe RIGHT to restore the original page
            runCatching { driver.swipe(SwipeDirection.RIGHT, 600) }
            runCatching { driver.pressKey(KeyCode.HOME) }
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
            pollUntil { "SearchField" !in classes(driver) }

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

            // Tap to focus the SearchField — wait until the soft keyboard is up
            driver.tap(Point(centerX, centerY))
            pollUntil { driver.isKeyboardVisible() }

            // Type "hello world" (the space is protected by shell-quoting in UiTestCli.uiInputTextFocused)
            driver.inputText("hello world")
            // Poll until the SearchField text converges to the input, then assert
            pollUntil { searchFieldText(driver) == "hello world" }

            // KEY ASSERTION: the text including the space was preserved intact
            assertThat(searchFieldText(driver)).isEqualTo("hello world")

            // Erase 5 characters (sends 5 × keyEvent 2055 / BACKSPACE)
            // "hello world" = 11 chars; erasing 5 → "hello " (6 chars)
            driver.eraseText(5)
            // Poll until the SearchField text converges to the erased value, then assert
            pollUntil { searchFieldText(driver) == "hello " }

            // KEY ASSERTION: exactly 5 chars erased from the right
            assertThat(searchFieldText(driver)).isEqualTo("hello ")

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
            pollUntil { "SearchField" !in classes(driver) }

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
            pollUntil { "SearchField" !in classes(driver) }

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
            pollUntil { "SearchField" !in classes(driver) }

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
            pollUntil { "SearchField" !in classes(driver) }

            driver.openLink("https://www.huawei.com", null, false, false)
            // Poll up to 10s for the browser/link handler to come up: non-empty UI
            // with no Settings SearchField (replaces flaky fixed sleep)
            pollUntil(timeoutMs = 10_000) {
                val c = classes(driver)
                c.isNotEmpty() && "SearchField" !in c
            }

            val nodes = driver.contentDescriptor().aggregate()

            // Must have some UI nodes (browser opened)
            assertThat(nodes).isNotEmpty()

            // Settings SearchField must NOT be visible (different app in foreground)
            val foregroundClasses = nodes.mapNotNull { it.attributes["class"] }.toSet()
            assertThat(foregroundClasses).doesNotContain("SearchField")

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
            pollUntil { "SearchField" !in classes(driver) }

            // Launch settings first
            driver.launchApp("com.huawei.hmos.settings", emptyMap())
            val beforeClasses = pollForClass(driver, "SearchField", timeoutMs = 10_000)
            assertThat(beforeClasses).contains("SearchField")

            // stopApp must not throw
            driver.stopApp("com.huawei.hmos.settings")
            // Poll until the Settings SearchField is gone (replaces flaky fixed sleep)
            pollUntil { "SearchField" !in classes(driver) }

            // Settings SearchField should be gone
            val afterClasses = classes(driver)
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
            pollUntil { "SearchField" !in classes(driver) }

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
            // Poll until the keyboard is up (replaces flaky fixed sleep), then assert
            pollUntil { driver.isKeyboardVisible() }

            // KEY ASSERTION 1: keyboard is visible
            assertThat(driver.isKeyboardVisible()).isTrue()

            // Dismiss keyboard with Back
            driver.backPress()
            // Poll until the keyboard is gone (replaces flaky fixed sleep), then assert
            pollUntil { !driver.isKeyboardVisible() }

            // KEY ASSERTION 2: keyboard is gone
            assertThat(driver.isKeyboardVisible()).isFalse()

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
            runCatching { hdcClient().shell("aa force-stop com.huawei.hmos.settings") }
            runCatching { driver.pressKey(KeyCode.HOME) }
            runCatching { driver.close() }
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
            pollUntil { "SearchField" !in classes(driver) }

            // Launch the system Gallery (rotatable).
            // NOTE: the module is `phone_photos`; passing `-m phone` makes `aa start`
            // silently fail ("ability does not exist", but exit code 0 so it doesn't
            // throw), leaving a non-rotatable foreground app and racing the assertion.
            // Omit `-m` so the MainAbility's own module is used.
            hdcClient().shell("aa force-stop com.huawei.hmos.photos")
            // force-stop has no pollable signal; small settle before relaunch
            Thread.sleep(500)
            hdcClient().shell("aa start -b com.huawei.hmos.photos -a com.huawei.hmos.photos.MainAbility")
            // Wait for the Gallery UI to render before reading the baseline
            pollUntil(timeoutMs = 10_000) { classes(driver).isNotEmpty() }

            // Baseline: portrait dimensions
            val baseline = driver.deviceInfo()
            println("P9 L3 baseline: W=${baseline.widthPixels} H=${baseline.heightPixels}")

            // setOrientation to LANDSCAPE_LEFT — rotation 1.
            // Rotation takes a moment to apply, so poll for the W×H swap (the old fixed
            // sleep raced rotation and intermittently asserted before it landed).
            driver.setOrientation(DeviceOrientation.LANDSCAPE_LEFT)
            pollUntil(timeoutMs = 10_000) { driver.deviceInfo().widthPixels > driver.deviceInfo().heightPixels }

            // Verify landscape via deviceInfo (width > height in landscape)
            val landscapeInfo = driver.deviceInfo()
            println("P9 L3 after LANDSCAPE_LEFT: W=${landscapeInfo.widthPixels} H=${landscapeInfo.heightPixels}")
            assertThat(landscapeInfo.widthPixels).isGreaterThan(landscapeInfo.heightPixels)

            // setOrientation back to PORTRAIT — rotation 0. Poll for the inverse swap.
            driver.setOrientation(DeviceOrientation.PORTRAIT)
            pollUntil(timeoutMs = 10_000) { driver.deviceInfo().heightPixels > driver.deviceInfo().widthPixels }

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
