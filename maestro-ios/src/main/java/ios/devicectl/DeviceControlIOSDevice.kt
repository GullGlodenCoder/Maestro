package ios.devicectl

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.runCatching
import device.IOSDevice
import device.IOSScreenRecording
import hierarchy.ViewHierarchy
import okio.Sink
import org.slf4j.LoggerFactory
import util.IOSLaunchArguments.toIOSLaunchArguments
import util.LocalIOSDevice
import xcuitest.api.DeviceInfo
import xcuitest.api.GesturePointer
import xcuitest.installer.LocalXCTestInstaller
import java.io.InputStream

class DeviceControlIOSDevice(override val deviceId: String) : IOSDevice {

    private val localIOSDevice by lazy { LocalIOSDevice() }

    companion object {
        private val logger = LoggerFactory.getLogger(DeviceControlIOSDevice::class.java)
    }

    override fun open() {
        TODO("Not yet implemented")
    }

    override fun deviceInfo(): DeviceInfo {
        TODO("Not yet implemented")
    }

    override fun viewHierarchy(excludeKeyboardElements: Boolean): ViewHierarchy {
        TODO("Not yet implemented")
    }

    override fun tap(x: Int, y: Int) {
        TODO("Not yet implemented")
    }

    override fun longPress(x: Int, y: Int, durationMs: Long) {
        TODO("Not yet implemented")
    }

    override fun scroll(xStart: Double, yStart: Double, xEnd: Double, yEnd: Double, duration: Double) {
        TODO("Not yet implemented")
    }

    override fun performGesture(pointers: List<GesturePointer>) {
        TODO("Not yet implemented")
    }

    override fun input(text: String) {
        TODO("Not yet implemented")
    }

    override fun install(stream: InputStream) {
        localIOSDevice.install(deviceId, stream)
    }

    override fun uninstall(id: String) {
        localIOSDevice.uninstall(deviceId, id)
    }

    override fun clearAppState(id: String) {
        throw UnsupportedOperationException(
            "clearState is not supported on a physical iOS device — devicectl exposes no data-clear " +
                "verb. Uninstall and reinstall the app to reset its state, or run this flow on a Simulator."
        )
    }

    override fun clearKeychain(): Result<Unit, Throwable> {
        throw UnsupportedOperationException(
            "clearKeychain is not supported on a physical iOS device — there is no public tool to reset " +
                "another app's keychain. Reinstalling the app clears its keychain items."
        )
    }

    override fun launch(id: String, launchArguments: Map<String, Any>) {
        localIOSDevice.launch(deviceId, id, launchArguments.toIOSLaunchArguments())
    }

    override fun stop(id: String) {
        error("not supported")
    }

    override fun isKeyboardVisible(): Boolean {
        TODO("Not yet implemented")
    }

    override fun openLink(link: String): Result<Unit, Throwable> {
        return runCatching {
            localIOSDevice.openLink(deviceId, link)
        }
    }

    override fun takeScreenshot(out: Sink, compressed: Boolean) {
        TODO("Not yet implemented")
    }

    override fun startScreenRecording(out: Sink): IOSScreenRecording {
        throw UnsupportedOperationException(
            "Screen recording is not supported on a physical iOS device via devicectl. Record the screen " +
                "with QuickTime Player (File → New Movie Recording → select the device), or use a Simulator."
        )
    }

    override fun setLocation(latitude: Double, longitude: Double): Result<Unit, Throwable> {
        throw UnsupportedOperationException(
            "setLocation is not supported on a physical iOS device — Apple exposes no tool to inject a mock " +
                "GPS location. Use the iOS Simulator, or a debug build that reads a location from a launch argument."
        )
    }

    override fun setOrientation(orientation: String) {
        TODO("Not yet implemented")
    }

    override fun isShutdown(): Boolean {
        TODO("Not yet implemented")
    }

    override fun isScreenStatic(): Boolean {
        TODO("Not yet implemented")
    }

    override fun setPermissions(id: String, permissions: Map<String, String>) {
        // No `simctl privacy` equivalent exists for physical devices; this is a deliberate no-op.
        if (permissions.isNotEmpty()) {
            logger.warn(
                "setPermissions has no effect on a physical iOS device — handle the system permission " +
                    "dialog in your flow with `tapOn` (e.g. \"Allow While Using App\")."
            )
        }
    }

    override fun pressKey(name: String) {
        TODO("Not yet implemented")
    }

    override fun pressButton(name: String) {
        TODO("Not yet implemented")
    }

    override fun eraseText(charactersToErase: Int) {
        TODO("Not yet implemented")
    }

    override fun addMedia(path: String) {
        throw UnsupportedOperationException(
            "addMedia is not supported on a physical iOS device — there is no public tool to inject media " +
                "into the photo library. Add media manually (AirDrop/Finder), or run this flow on a Simulator."
        )
    }

    override fun close() {
        logger.info("[Start] Uninstall the runner app")
        uninstall(id = LocalXCTestInstaller.UI_TEST_RUNNER_APP_BUNDLE_ID)
        logger.info("[Done] Uninstall the runner app")
    }
}