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
import maestro.ScreenRecording
import maestro.SwipeDirection
import maestro.TreeNode
import maestro.ViewHierarchy
import maestro.device.Device
import maestro.device.DeviceOrientation
import maestro.device.Platform
import maestro.harmony.HarmonyHierarchyParser
import maestro.harmony.HdcClient
import maestro.harmony.UiTestCli
import okio.Sink
import okio.buffer
import org.slf4j.LoggerFactory
import java.io.File

/**
 * HarmonyOS driver skeleton — Phase P2.
 *
 * Lifecycle (open/close) is fully implemented.
 * Methods required in later phases throw [UnsupportedOperationException].
 *
 * open() verifies connectivity via [listTargetsFn] (defaults to [HdcClient.listTargets])
 * and sets [open] = true.
 * It does NOT start the uitest daemon (deferred to a later phase).
 *
 * close() sets [open] = false.
 * Daemon/port-forward teardown will be added by the phase that introduces the forward.
 *
 * @param listTargetsFn Injectable function for listing connected targets — allows unit testing
 *   without a real device. Defaults to [HdcClient.listTargets].
 */
class HarmonyDriver(
    private val hdc: HdcClient,
    private val uiTest: UiTestCli = UiTestCli(hdc),
    private val listTargetsFn: () -> List<Pair<String, Device.DeviceType>> =
        { HdcClient.listTargets() },
) : Driver {

    private var open = false
    private val hierarchyParser = HarmonyHierarchyParser()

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
        // Daemon/port-forward teardown will be added by the phase that introduces the forward.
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
    // Methods deferred to P5 (input)
    // -------------------------------------------------------------------------

    override fun tap(point: Point): Unit = notYet("tap")

    override fun longPress(point: Point): Unit = notYet("longPress")

    override fun swipe(start: Point, end: Point, durationMs: Long): Unit = notYet("swipe")

    override fun swipe(swipeDirection: SwipeDirection, durationMs: Long): Unit = notYet("swipe")

    override fun swipe(elementPoint: Point, direction: SwipeDirection, durationMs: Long): Unit =
        notYet("swipe")

    override fun scrollVertical(): Unit = notYet("scrollVertical")

    override fun inputText(text: String): Unit = notYet("inputText")

    override fun eraseText(charactersToErase: Int): Unit = notYet("eraseText")

    override fun pressKey(code: KeyCode): Unit = notYet("pressKey")

    override fun backPress(): Unit = notYet("backPress")

    override fun waitUntilScreenIsStatic(timeoutMs: Long): Boolean = notYet("waitUntilScreenIsStatic")

    override fun waitForAppToSettle(
        initialHierarchy: ViewHierarchy?,
        appId: String?,
        timeoutMs: Int?,
    ): ViewHierarchy? = notYet("waitForAppToSettle")

    // -------------------------------------------------------------------------
    // Methods deferred to P6 (app management)
    // -------------------------------------------------------------------------

    override fun launchApp(appId: String, launchArguments: Map<String, Any>): Unit =
        notYet("launchApp")

    override fun stopApp(appId: String): Unit = notYet("stopApp")

    override fun killApp(appId: String): Unit = notYet("killApp")

    override fun clearAppState(appId: String): Unit = notYet("clearAppState")

    override fun openLink(link: String, appId: String?, autoVerify: Boolean, browser: Boolean): Unit =
        notYet("openLink")

    override fun setPermissions(appId: String, permissions: Map<String, String>): Unit =
        notYet("setPermissions")

    override fun addMedia(mediaFiles: List<File>): Unit = notYet("addMedia")

    override fun hideKeyboard(): Unit = notYet("hideKeyboard")

    // -------------------------------------------------------------------------
    // Methods deferred to P7 (system / misc)
    // -------------------------------------------------------------------------

    override fun setLocation(latitude: Double, longitude: Double): Unit = notYet("setLocation")

    override fun setOrientation(orientation: DeviceOrientation): Unit = notYet("setOrientation")

    override fun setProxy(host: String, port: Int): Unit = notYet("setProxy")

    override fun resetProxy(): Unit = notYet("resetProxy")

    override fun setAirplaneMode(enabled: Boolean): Unit = notYet("setAirplaneMode")

    override fun isAirplaneModeEnabled(): Boolean = notYet("isAirplaneModeEnabled")

    override fun startScreenRecording(out: Sink): ScreenRecording = notYet("startScreenRecording")

    override fun isKeyboardVisible(): Boolean = notYet("isKeyboardVisible")

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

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

    private fun <T> notYet(method: String): T =
        throw UnsupportedOperationException("HarmonyDriver: $method not yet implemented")

    companion object {
        private val LOGGER = LoggerFactory.getLogger(HarmonyDriver::class.java)
    }
}
