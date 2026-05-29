package maestro.device

import com.google.common.truth.Truth.assertThat
import maestro.device.Device
import maestro.device.DeviceService
import maestro.device.DeviceSpec
import maestro.device.Platform
import org.junit.jupiter.api.Test

/**
 * Unit tests for [DeviceService.listHarmonyDevices].
 *
 * The listTargetsFn seam is injected directly — no real hdc process is spawned.
 */
internal class DeviceServiceHarmonyTest {

    // -------------------------------------------------------------------------
    // listHarmonyDevices
    // -------------------------------------------------------------------------

    @Test
    fun `single USB target maps to one HARMONY REAL Connected device`() {
        val serial = "56T0225315000402"
        val result = DeviceService.listHarmonyDevices {
            listOf(serial to Device.DeviceType.REAL)
        }

        assertThat(result).hasSize(1)
        val device = result[0] as Device.Connected
        assertThat(device.instanceId).isEqualTo(serial)
        assertThat(device.platform).isEqualTo(Platform.HARMONY)
        assertThat(device.deviceType).isEqualTo(Device.DeviceType.REAL)
        assertThat(device.description).isEqualTo("HarmonyOS device $serial")
        assertThat(device.deviceSpec).isEqualTo(DeviceSpec.Harmony.DEFAULT)
    }

    @Test
    fun `TCP loopback target maps to HARMONY EMULATOR Connected device`() {
        val serial = "127.0.0.1:5555"
        val result = DeviceService.listHarmonyDevices {
            listOf(serial to Device.DeviceType.EMULATOR)
        }

        assertThat(result).hasSize(1)
        val device = result[0] as Device.Connected
        assertThat(device.instanceId).isEqualTo(serial)
        assertThat(device.platform).isEqualTo(Platform.HARMONY)
        assertThat(device.deviceType).isEqualTo(Device.DeviceType.EMULATOR)
    }

    @Test
    fun `multiple targets produce one Connected device each`() {
        val result = DeviceService.listHarmonyDevices {
            listOf(
                "USB_DEV_1" to Device.DeviceType.REAL,
                "127.0.0.1:5555" to Device.DeviceType.EMULATOR,
            )
        }

        assertThat(result).hasSize(2)
        assertThat(result[0]).isInstanceOf(Device.Connected::class.java)
        assertThat(result[1]).isInstanceOf(Device.Connected::class.java)
        assertThat((result[0] as Device.Connected).deviceType).isEqualTo(Device.DeviceType.REAL)
        assertThat((result[1] as Device.Connected).deviceType).isEqualTo(Device.DeviceType.EMULATOR)
    }

    @Test
    fun `empty target list produces empty result`() {
        val result = DeviceService.listHarmonyDevices { emptyList() }
        assertThat(result).isEmpty()
    }

    @Test
    fun `exception from listTargetsFn returns empty list without crashing`() {
        val result = DeviceService.listHarmonyDevices {
            throw RuntimeException("hdc not on PATH")
        }
        assertThat(result).isEmpty()
    }

    @Test
    fun `all returned devices use DeviceSpec Harmony DEFAULT`() {
        val result = DeviceService.listHarmonyDevices {
            listOf(
                "DEV_A" to Device.DeviceType.REAL,
                "DEV_B" to Device.DeviceType.REAL,
            )
        }

        result.forEach { device ->
            assertThat((device as Device.Connected).deviceSpec).isEqualTo(DeviceSpec.Harmony.DEFAULT)
        }
    }
}
