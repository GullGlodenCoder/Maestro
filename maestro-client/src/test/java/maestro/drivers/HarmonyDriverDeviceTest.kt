package maestro.drivers

import com.google.common.truth.Truth.assertThat
import maestro.harmony.HdcClient
import okio.Buffer
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/**
 * Task 3.4 — On-device READ-ONLY smoke tests.
 *
 * Tagged `harmony-device` so default CI skips them (only runs if `-Dtests.tags=harmony-device` or
 * equivalent is set). These tests require the device `56T0225315000402` to be connected via USB.
 *
 * The tests only call READ-ONLY hdc commands (dumpLayout, screenCap) — no device mutation.
 */
@Tag("harmony-device")
class HarmonyDriverDeviceTest {

    private val DEVICE_SERIAL = "56T0225315000402"

    private fun buildRealDriver(): HarmonyDriver {
        val hdc = HdcClient(DEVICE_SERIAL)
        return HarmonyDriver(hdc = hdc)
    }

    @Test
    fun `contentDescriptor returns non-empty tree with bounds on real device`() {
        val driver = buildRealDriver()
        driver.open()
        try {
            val tree = driver.contentDescriptor(excludeKeyboardElements = false)
            val allNodes = tree.aggregate()

            assertThat(allNodes).isNotEmpty()

            // At least one node must have a non-blank bounds value
            val nodesWithBounds = allNodes.filter { node ->
                node.attributes["bounds"]?.isNotBlank() == true
            }
            assertThat(nodesWithBounds).isNotEmpty()
        } finally {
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
            driver.close()
        }
    }
}
