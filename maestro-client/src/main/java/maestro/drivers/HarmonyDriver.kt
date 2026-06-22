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

package maestro.drivers

import maestro.Capability
import maestro.DeviceInfo
import maestro.Driver
import maestro.KeyCode
import maestro.Point
import maestro.PointerPath
import maestro.ScreenRecording
import maestro.SwipeDirection
import maestro.TreeNode
import maestro.ViewHierarchy
import maestro.device.Device
import maestro.device.DeviceOrientation
import maestro.device.Platform
import maestro.harmony.HarmonyAppManager
import maestro.harmony.HarmonyHierarchyParser
import maestro.harmony.HarmonyKeyMap
import maestro.harmony.HarmonyScreenRecording
import maestro.harmony.HarmonySwipeUtils
import maestro.harmony.HdcClient
import maestro.harmony.UiTestCli
import maestro.harmony.UiTestDaemonClient
import maestro.harmony.shellQuote
import maestro.utils.ScreenshotUtils
import okio.Sink
import okio.buffer
import org.slf4j.LoggerFactory
import java.io.File

/**
 * HarmonyOS driver — read, write, and app-lifecycle capabilities fully implemented.
 *
 * Implemented capabilities (27 of ~40 Driver methods):
 *  - Connectivity: [open]/[close]/[isShutdown], [capabilities], [name]
 *  - Screen/hierarchy: [deviceInfo], [contentDescriptor], [takeScreenshot]
 *  - Input: [tap], [longPress], [backPress], [pressKey], [swipe], [scrollVertical],
 *    [inputText], [eraseText], [hideKeyboard], [isKeyboardVisible]
 *  - Wait: [waitUntilScreenIsStatic], [waitForAppToSettle]
 *  - App lifecycle: [launchApp], [stopApp], [killApp], [clearAppState], [openLink]
 *  - No-ops (matched to Android): [clearKeychain], [isUnicodeInputSupported]
 *
 * 7 system capabilities are GAPs that throw [UnsupportedOperationException]:
 *  setPermissions (non-empty map), addMedia, setLocation,
 *  setProxy, resetProxy, setAirplaneMode, isAirplaneModeEnabled.
 *  See docs/superpowers/plans/harmony-capability-matrix.md for the full matrix.
 *
 * All shell arguments passed to `hdc shell` are quoted via [shellQuote] to prevent
 * word-splitting on URLs, bundle names, or launch-arg values that contain shell-special
 * characters (?, &, ;, space, etc.).
 *
 * @param listTargetsFn Injectable function for listing connected targets — allows unit testing
 *   without a real device. Defaults to [HdcClient.listTargets].
 */
class HarmonyDriver(
    private val hdc: HdcClient,
    private val uiTest: UiTestCli = UiTestCli(hdc),
    private val listTargetsFn: () -> List<Pair<String, Device.DeviceType>> =
        { HdcClient.listTargets() },
    private val appManager: HarmonyAppManager = HarmonyAppManager(hdc),
    /**
     * Injectable factory for creating the uitest daemon client.
     * Defaults to a standard [UiTestDaemonClient] backed by the real HdcClient.
     * Can be replaced in unit tests to inject a pre-configured fake.
     */
    private val daemonFactory: (() -> UiTestDaemonClient)? = null,
    /**
     * Factory for screen recordings. Seam for tests; the production default streams from
     * the uitest daemon capture API and encodes via jcodec. The factory OWNS starting the
     * recording — the driver does not call start() separately.
     */
    private val screenRecordingFactory: (Sink) -> ScreenRecording = { out ->
        // Assumes the daemon on its default port 8012; a custom daemonFactory using a
        // different port must supply a matching screenRecordingFactory.
        HarmonyScreenRecording(out = out).also { it.start() }
    },
) : Driver {

    private var open = false
    private val hierarchyParser = HarmonyHierarchyParser()

    /**
     * Lazily-initialised daemon client used by [setOrientation].
     * Created on first use and torn down in [close].
     */
    private var daemon: UiTestDaemonClient? = null

    // -------------------------------------------------------------------------
    // Fully implemented methods
    // -------------------------------------------------------------------------

    override fun name(): String = "HarmonyOS Driver (${hdc.serial})"

    override fun open() {
        val connected = listTargetsFn()
            .map { it.first }
            .contains(hdc.serial)
        if (!connected) {
            throw IllegalStateException(
                "HarmonyDriver: device '${hdc.serial}' not found in `hdc list targets`. " +
                    "Make sure the device is connected."
            )
        }
        open = true
        LOGGER.info("HarmonyDriver opened for device '${hdc.serial}'")
    }

    override fun close() {
        daemon?.close()
        daemon = null
        open = false
        LOGGER.info("HarmonyDriver closed for device '${hdc.serial}'")
    }

    override fun isShutdown(): Boolean = !open

    override fun capabilities(): List<Capability> = listOf(Capability.FAST_HIERARCHY)

    override fun clearKeychain() {
        // No-op — matches Android driver behaviour
        LOGGER.debug("HarmonyDriver: clearKeychain is a no-op on HarmonyOS")
    }

    override fun isUnicodeInputSupported(): Boolean = false

    // -------------------------------------------------------------------------
    // Methods deferred to P3 (screen / hierarchy)
    // -------------------------------------------------------------------------

    override fun deviceInfo(): DeviceInfo {
        val tree = hierarchyParser.parse(uiTest.dumpLayout())
        // Root bounds "[0,0][1320,2120]" → width=1320, height=2120
        val bounds = tree.attributes["bounds"] ?: "[0,0][0,0]"
        val (w, h) = parseBoundsSize(bounds)
        return DeviceInfo(
            platform = Platform.HARMONY,
            widthPixels = w,
            heightPixels = h,
            widthGrid = w,
            heightGrid = h,
        )
    }

    override fun contentDescriptor(excludeKeyboardElements: Boolean): TreeNode {
        val tree = hierarchyParser.parse(uiTest.dumpLayout())
        return if (excludeKeyboardElements) tree.excludeKeyboardElements() ?: tree else tree
    }

    override fun takeScreenshot(out: Sink, compressed: Boolean) {
        val bytes = uiTest.screenCap()
        out.buffer().use { it.write(bytes) }
    }

    // -------------------------------------------------------------------------
    // Methods implemented in P5 (input)
    // -------------------------------------------------------------------------

    override fun tap(point: Point) {
        uiTest.uiInputClick(point.x, point.y)
    }

    override fun longPress(point: Point) {
        uiTest.uiInputLongClick(point.x, point.y)
    }

    override fun backPress() {
        uiTest.uiInputKey("Back")
    }

    override fun pressKey(code: KeyCode) {
        uiTest.uiInputKey(HarmonyKeyMap.map(code))
    }

    override fun swipe(start: Point, end: Point, durationMs: Long) {
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs)
        uiTest.uiInputSwipe(start.x, start.y, end.x, end.y, velocity)
    }

    override fun performGesture(pointers: List<PointerPath>) {
        // Harmony's reachable input layer (uitest uiInput swipe) is single-pointer and
        // velocity-based start->end only. Multi-pointer gestures (e.g. pinch) have no verified
        // primitive, so they degrade loudly rather than silently misbehaving. Capability
        // MULTITOUCH is intentionally NOT advertised (see capabilities()).
        require(pointers.isNotEmpty()) { "performGesture: no pointers" }
        if (pointers.size > 1) {
            throw UnsupportedOperationException(
                "HarmonyDriver: multi-pointer gestures (e.g. pinch) are not supported — " +
                    "the reachable uitest input layer is single-pointer only."
            )
        }
        val keyframes = pointers.single().keyframes
        require(keyframes.size >= 2) { "performGesture: pointer needs >= 2 keyframes" }
        val start = keyframes.first().point
        val end = keyframes.last().point
        val durationMs = (keyframes.last().timeMs - keyframes.first().timeMs).coerceAtLeast(1)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs)
        uiTest.uiInputSwipe(start.x, start.y, end.x, end.y, velocity)
    }

    override fun swipe(swipeDirection: SwipeDirection, durationMs: Long) {
        val info = deviceInfo()
        val w = info.widthGrid
        val h = info.heightGrid
        val (start, end) = when (swipeDirection) {
            SwipeDirection.UP -> {
                // Scroll content upward: finger moves from center (0.5w,0.5h) to (0.5w,0.1h)
                Point((w * 0.5f).toInt(), (h * 0.5f).toInt()) to
                    Point((w * 0.5f).toInt(), (h * 0.1f).toInt())
            }
            SwipeDirection.DOWN -> {
                // Scroll content downward: finger moves from (0.5w,0.2h) to (0.5w,0.9h)
                Point((w * 0.5f).toInt(), (h * 0.2f).toInt()) to
                    Point((w * 0.5f).toInt(), (h * 0.9f).toInt())
            }
            SwipeDirection.RIGHT -> {
                // Swipe right: finger moves from (0.1w,0.5h) to (0.9w,0.5h)
                Point((w * 0.1f).toInt(), (h * 0.5f).toInt()) to
                    Point((w * 0.9f).toInt(), (h * 0.5f).toInt())
            }
            SwipeDirection.LEFT -> {
                // Swipe left: finger moves from (0.9w,0.5h) to (0.1w,0.5h)
                Point((w * 0.9f).toInt(), (h * 0.5f).toInt()) to
                    Point((w * 0.1f).toInt(), (h * 0.5f).toInt())
            }
        }
        swipe(start, end, durationMs)
    }

    override fun swipe(elementPoint: Point, direction: SwipeDirection, durationMs: Long) {
        val info = deviceInfo()
        val w = info.widthGrid
        val h = info.heightGrid
        val end = when (direction) {
            SwipeDirection.UP -> Point(elementPoint.x, (h * 0.1f).toInt())
            SwipeDirection.DOWN -> Point(elementPoint.x, (h * 0.9f).toInt())
            SwipeDirection.RIGHT -> Point((w * 0.9f).toInt(), elementPoint.y)
            SwipeDirection.LEFT -> Point((w * 0.1f).toInt(), elementPoint.y)
        }
        swipe(elementPoint, end, durationMs)
    }

    override fun scrollVertical() {
        swipe(SwipeDirection.UP, 400)
    }

    override fun inputText(text: String) {
        uiTest.uiInputTextFocused(text)
    }

    override fun eraseText(charactersToErase: Int) {
        val delKey = HarmonyKeyMap.map(KeyCode.BACKSPACE)
        repeat(charactersToErase) {
            uiTest.uiInputKey(delKey)
        }
    }

    override fun waitUntilScreenIsStatic(timeoutMs: Long): Boolean {
        return ScreenshotUtils.waitUntilScreenIsStatic(timeoutMs, SCREENSHOT_DIFF_THRESHOLD, this)
    }

    override fun waitForAppToSettle(
        initialHierarchy: ViewHierarchy?,
        appId: String?,
        timeoutMs: Int?,
    ): ViewHierarchy? {
        return ScreenshotUtils.waitForAppToSettle(initialHierarchy, this, timeoutMs)
    }

    // -------------------------------------------------------------------------
    // Methods implemented in P6 (app management)
    // -------------------------------------------------------------------------

    /**
     * Launch [appId] via `aa start -b <bundle> -a <ability> -m <module>`.
     *
     * [launchArguments] values are appended as typed aa flags:
     *   - String → `--ps <key> <value>`
     *   - Int / Long → `--pi <key> <value>`
     *   - Boolean → `--pb <key> <value>`
     *   - null → `--psn <key>`
     *   - other → `--ps <key> <toString>`
     *
     * The main ability is resolved once per bundle by [HarmonyAppManager] (cached).
     */
    override fun launchApp(appId: String, launchArguments: Map<String, Any>) {
        val info = appManager.resolveMainAbility(appId)
        val cmd = buildString {
            append("aa start -b ${shellQuote(info.bundle)} -a ${shellQuote(info.ability)} -m ${shellQuote(info.module)}")
            for ((key, value) in launchArguments) {
                val qKey = shellQuote(key)
                when (value) {
                    is Boolean -> append(" --pb $qKey $value")
                    is Int -> append(" --pi $qKey $value")
                    is Long -> append(" --pi $qKey $value")
                    else -> append(" --ps $qKey ${shellQuote(value.toString())}")
                }
            }
        }
        LOGGER.info("HarmonyDriver: launchApp → $cmd")
        hdc.shell(cmd)
    }

    /**
     * Stop [appId] via `aa force-stop <bundle>`.
     * Matches Android's `am force-stop` semantics (no-throw if not running).
     */
    override fun stopApp(appId: String) {
        LOGGER.info("HarmonyDriver: stopApp → aa force-stop $appId")
        hdc.shell("aa force-stop ${shellQuote(appId)}")
    }

    /**
     * Kill [appId] via `aa force-stop <bundle>`.
     * HarmonyOS has no separate "kill without clearing" command; force-stop is the
     * closest equivalent (same as Android's killApp which uses `am kill`).
     */
    override fun killApp(appId: String) {
        LOGGER.info("HarmonyDriver: killApp → aa force-stop $appId")
        hdc.shell("aa force-stop ${shellQuote(appId)}")
    }

    /**
     * Clear app data and cache via `bm clean -n <bundle> -d` (data) then `-c` (cache).
     * Both commands are always run regardless of app state.
     */
    override fun clearAppState(appId: String) {
        LOGGER.info("HarmonyDriver: clearAppState → bm clean -n $appId -d / -c")
        val qAppId = shellQuote(appId)
        hdc.shell("bm clean -n $qAppId -d")
        hdc.shell("bm clean -n $qAppId -c")
    }

    /**
     * Open [link] via `aa start -U <uri>`.
     * [appId], [autoVerify], and [browser] are ignored — HarmonyOS resolves the
     * intent handler automatically from the URI scheme/host.
     */
    override fun openLink(link: String, appId: String?, autoVerify: Boolean, browser: Boolean) {
        LOGGER.info("HarmonyDriver: openLink → aa start -U $link")
        hdc.shell("aa start -U ${shellQuote(link)}")
    }

    /**
     * Dismiss the on-screen keyboard by sending a Back key event.
     * This matches Android's fallback behaviour when no dedicated IME-dismiss API exists.
     */
    override fun hideKeyboard() {
        LOGGER.info("HarmonyDriver: hideKeyboard → uiInput keyEvent Back")
        uiTest.uiInputKey("Back")
    }

    /**
     * GAP — HarmonyOS has no `hdc`-accessible shell verb to grant runtime permissions.
     * `atm dump` is read-only; `acl` is not present on this device.
     * A privileged on-device agent (e.g. ArkTS shell service) would be required.
     *
     * When [permissions] is empty (e.g. `permissions: {}` in a flow file), this is a
     * deliberate no-op: users commonly pass an empty map to skip the grant step
     * (see docs/harmonyos.md). Only a non-empty map — a real grant request — throws,
     * so that unexpected permission requirements surface loudly.
     */
    override fun setPermissions(appId: String, permissions: Map<String, String>) {
        if (permissions.isEmpty()) {
            LOGGER.debug("HarmonyDriver: setPermissions called with empty map — no-op (no hdc grant mechanism)")
            return
        }
        throw UnsupportedOperationException(
            "HarmonyDriver: setPermissions (grant) not supported on HarmonyOS — " +
                "no hdc grant mechanism; requires a privileged on-device agent"
        )
    }

    /**
     * GAP — HarmonyOS does not expose a media-library injection path accessible via `hdc`.
     *
     * `mediatool` supports recv/delete/query/ls but NOT inject/send.
     * `/storage/media/` and `/sdcard/` are inaccessible (Permission denied).
     * `am broadcast` (Android media scanner) is not available on HarmonyOS.
     *
     * Until a privileged media-inject mechanism is available (P7 capability matrix item),
     * this method is unsupported.
     */
    override fun addMedia(mediaFiles: List<File>) {
        throw UnsupportedOperationException(
            "HarmonyDriver: addMedia not supported on HarmonyOS — " +
                "no hdc-accessible media injection path exists (GAP: tracked for P7 capability matrix)"
        )
    }

    // -------------------------------------------------------------------------
    // Methods deferred to P7 (system / misc)
    // -------------------------------------------------------------------------

    /**
     * GAP — Mock GPS injection requires a privileged system API not accessible via `hdc`.
     * No `hdc shell` verb exists to simulate GNSS location; confirmed against P0 device facts.
     */
    override fun setLocation(latitude: Double, longitude: Double) {
        throw UnsupportedOperationException(
            "HarmonyDriver: setLocation not supported on HarmonyOS — " +
                "no platform CLI mechanism (see capability matrix)"
        )
    }

    /**
     * Rotate the display to [orientation] via the uitest daemon (`Driver.setDisplayRotation`).
     *
     * On first call this lazily starts the daemon and performs the `Driver.create` handshake.
     * Subsequent calls reuse the same connection.
     *
     * **Mapping** (matches AndroidDriver and the facts doc):
     * ```
     * PORTRAIT      → ROTATION_0   (0)
     * LANDSCAPE_LEFT  → ROTATION_90  (1)  — 90 ° clockwise
     * UPSIDE_DOWN   → ROTATION_180 (2)
     * LANDSCAPE_RIGHT → ROTATION_270 (3)  — 270 ° clockwise
     * ```
     *
     * **Requires the uitest agent on device** (`/data/local/tmp/agent.so`). If the daemon
     * does not start, [ensureStarted][UiTestDaemonClient.ensureStarted] throws a clear
     * [IllegalStateException] with setup instructions — that exception propagates here so
     * callers get an actionable error rather than a silent no-op.
     *
     * **Note:** rotation only takes visible effect when the foreground app honours orientation
     * changes (same caveat as Android per-activity orientation locks). Portrait-locked windows
     * (e.g. the launcher) will snap back even after a successful API call.
     */
    override fun setOrientation(orientation: DeviceOrientation) {
        LOGGER.info("HarmonyDriver: setOrientation($orientation)")

        // Lazy-init daemon: bring it up and create the Driver session on first use.
        val d = ensureDaemon()

        // Disable the auto-rotation lock so the driver can override it.
        d.setDisplayRotationEnabled(true)

        // Map DeviceOrientation → DisplayRotation int (matches AndroidDriver user_rotation values).
        val rotation = when (orientation) {
            DeviceOrientation.PORTRAIT -> 0
            DeviceOrientation.LANDSCAPE_LEFT -> 1
            DeviceOrientation.UPSIDE_DOWN -> 2
            DeviceOrientation.LANDSCAPE_RIGHT -> 3
        }
        d.setDisplayRotation(rotation)
    }

    /**
     * GAP — HarmonyOS provides no `settings put global http_proxy`-style CLI.
     * No hdc-shell proxy verb exists; confirmed against P0 device facts.
     */
    override fun setProxy(host: String, port: Int) {
        throw UnsupportedOperationException(
            "HarmonyDriver: setProxy not supported on HarmonyOS — " +
                "no platform CLI mechanism (see capability matrix)"
        )
    }

    /**
     * GAP — Counterpart to [setProxy]; same constraint applies.
     */
    override fun resetProxy() {
        throw UnsupportedOperationException(
            "HarmonyDriver: resetProxy not supported on HarmonyOS — " +
                "no platform CLI mechanism (see capability matrix)"
        )
    }

    /**
     * GAP — No connectivity CLI (`cmd connectivity`, `svc wifi`) is available via `hdc shell`.
     * Confirmed against P0 device facts.
     */
    override fun setAirplaneMode(enabled: Boolean) {
        throw UnsupportedOperationException(
            "HarmonyDriver: setAirplaneMode not supported on HarmonyOS — " +
                "no platform CLI mechanism (see capability matrix)"
        )
    }

    /**
     * GAP — Same connectivity CLI constraint as [setAirplaneMode].
     */
    override fun isAirplaneModeEnabled(): Boolean {
        throw UnsupportedOperationException(
            "HarmonyDriver: isAirplaneModeEnabled not supported on HarmonyOS — " +
                "no platform CLI mechanism (see capability matrix)"
        )
    }

    /**
     * Screen recording via the uitest daemon capture stream (`Captures.startCaptureScreen`).
     * Requires the device-deployed uitest agent — same precondition as [setOrientation];
     * run `maestro harmony setup-agent` to deploy it.
     */
    override fun startScreenRecording(out: Sink): ScreenRecording {
        LOGGER.info("HarmonyDriver: startScreenRecording")
        ensureDaemon()
        return screenRecordingFactory(out)
    }

    /**
     * Detect whether the soft keyboard is on screen by inspecting per-window layout.
     *
     * [UiTestCli.dumpLayoutPerWindow] (`uitest dumpLayout -i`) returns a JSON array of
     * window objects. When the HarmonyOS input method is visible, one of those windows
     * has `bundleName == "com.huawei.hmos.inputmethod"`. A substring match on the raw
     * JSON is sufficient and mirrors AndroidDriver's approach (which substring-matches
     * the Gboard IME id in the serialised hierarchy).
     *
     * The default merged dump ([UiTestCli.dumpLayout]) does NOT include the IME window —
     * per-window (`-i`) is mandatory here.
     */
    override fun isKeyboardVisible(): Boolean {
        val json = uiTest.dumpLayoutPerWindow()
        return "com.huawei.hmos.inputmethod" in json
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /** Bring up the uitest daemon (lazily, once) — throws an actionable error when agent.so is absent. */
    private fun ensureDaemon(): UiTestDaemonClient {
        daemon?.let { return it }
        val newDaemon = daemonFactory?.invoke() ?: UiTestDaemonClient(hdc)
        newDaemon.ensureStarted()
        newDaemon.create()
        daemon = newDaemon
        return newDaemon
    }

    /**
     * Recursively remove any subtree rooted at a HarmonyOS IME/keyboard window.
     * The IME window is identified by bundleName == "com.huawei.hmos.inputmethod".
     * Returns null if this node itself is the keyboard root (so the caller can drop it).
     */
    private fun TreeNode.excludeKeyboardElements(): TreeNode? {
        val bundleName = attributes["bundleName"]
        if (bundleName == "com.huawei.hmos.inputmethod") return null

        val filteredChildren = children.mapNotNull { it.excludeKeyboardElements() }
        return TreeNode(
            attributes = attributes,
            children = filteredChildren,
            clickable = clickable,
            enabled = enabled,
            focused = focused,
            checked = checked,
            selected = selected,
        )
    }

    /**
     * Parse a `[x1,y1][x2,y2]` bounds string and return Pair(width, height).
     * e.g. "[0,0][1320,2120]" → (1320, 2120).
     */
    private fun parseBoundsSize(bounds: String): Pair<Int, Int> {
        // Pattern: "[x1,y1][x2,y2]"
        val regex = Regex("""\[(\d+),(\d+)]\[(\d+),(\d+)]""")
        val match = regex.find(bounds) ?: return Pair(0, 0)
        val (x1, y1, x2, y2) = match.destructured
        return Pair(x2.toInt() - x1.toInt(), y2.toInt() - y1.toInt())
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(HarmonyDriver::class.java)
        private const val SCREENSHOT_DIFF_THRESHOLD = 0.005
    }
}
