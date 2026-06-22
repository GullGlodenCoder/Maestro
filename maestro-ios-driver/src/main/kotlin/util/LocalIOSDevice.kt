package util

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import maestro.utils.TempFileHandler
import org.rauschig.jarchivelib.ArchiveFormat
import org.rauschig.jarchivelib.ArchiverFactory
import java.io.File
import java.io.InputStream

class DeviceCtlProcess {

    fun devicectlDevicesOutput(): File {
        val tempOutput = File.createTempFile("devicectl_response", ".json")
        ProcessBuilder(listOf("xcrun", "devicectl", "--json-output", tempOutput.path, "list", "devices"))
            .redirectError(ProcessBuilder.Redirect.PIPE).start().apply {
                waitFor()
            }

        return tempOutput
    }
}

class LocalIOSDevice(private val deviceCtlProcess: DeviceCtlProcess = DeviceCtlProcess()) {

    fun uninstall(deviceId: String, bundleIdentifier: String) {
        CommandLineUtils.runCommand(
            listOf(
                "xcrun",
                "devicectl",
                "device",
                "uninstall",
                "app",
                "--device",
                deviceId,
                bundleIdentifier
            )
        )
    }

    /**
     * Launches an installed app on a physical device via `devicectl`. The real-device
     * counterpart to the simulator's `simctl launch`. `--terminate-existing` makes repeated
     * launches deterministic (fresh foreground instance), matching the runner launch path.
     */
    fun launch(deviceId: String, bundleIdentifier: String, launchArguments: List<String> = emptyList()) {
        CommandLineUtils.runCommand(
            listOf(
                "xcrun",
                "devicectl",
                "device",
                "process",
                "launch",
                "--terminate-existing",
                "--device",
                deviceId,
                // `--` ends devicectl's own option parsing so the app's launch arguments — which
                // IOSLaunchArguments prefixes with `-` — aren't mistaken for devicectl flags.
                "--",
                bundleIdentifier,
            ) + launchArguments
        )
    }

    /**
     * Opens a URL on a physical device. There is no `simctl openurl` equivalent for real
     * devices, so the link is handed to Safari through devicectl's `--payload-url`; the system
     * then resolves http(s) links and registered URL schemes, matching simulator behaviour.
     */
    fun openLink(deviceId: String, link: String) {
        CommandLineUtils.runCommand(
            listOf(
                "xcrun",
                "devicectl",
                "device",
                "process",
                "launch",
                "--terminate-existing",
                "--device",
                deviceId,
                "--payload-url",
                link,
                "com.apple.mobilesafari",
            )
        )
    }

    /**
     * Installs a zipped `.app` onto a physical device via `devicectl`. Mirrors the simulator's
     * stream-install: extract the archive, locate the `.app` bundle, then install it.
     */
    fun install(deviceId: String, stream: InputStream) {
        val extractDir = TempFileHandler().createTempDirectory()

        ArchiverFactory
            .createArchiver(ArchiveFormat.ZIP)
            .extract(stream, extractDir)

        val app = extractDir.walk()
            .firstOrNull { it.name.endsWith(".app") }
            ?: throw IllegalStateException("No .app bundle found in install archive for device $deviceId")

        LocalIOSDeviceController.install(deviceId, app.toPath())
    }

    fun listDeviceViaDeviceCtl(deviceId: String): DeviceCtlResponse.Device {
        val tempOutput = File.createTempFile("devicectl_response", ".json")
        try {
            ProcessBuilder(listOf("xcrun" , "devicectl", "--json-output", tempOutput.path, "list", "devices"))
                .redirectError(ProcessBuilder.Redirect.PIPE).start().apply {
                    waitFor()
                }
            val bytes = tempOutput.readBytes()
            val response = String(bytes)

            val jacksonObjectMapper = jacksonObjectMapper()
            jacksonObjectMapper.configure(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES, false)
            val deviceCtlResponse = jacksonObjectMapper.readValue<DeviceCtlResponse>(response)
            return deviceCtlResponse.result.devices.find {
                it.hardwareProperties?.udid == deviceId
            } ?: throw IllegalArgumentException("iOS device with identifier $deviceId not connected or available")
        } finally {
            tempOutput.delete()
        }
    }

    fun listDeviceViaDeviceCtl(): List<DeviceCtlResponse.Device> {
        val tempOutput = deviceCtlProcess.devicectlDevicesOutput()
        try {
            val bytes = tempOutput.readBytes()
            val response = String(bytes)

            val deviceCtlResponse = jacksonObjectMapper().readValue<DeviceCtlResponse>(response)
            return deviceCtlResponse.result.devices
        } finally {
            tempOutput.delete()
        }
    }
}