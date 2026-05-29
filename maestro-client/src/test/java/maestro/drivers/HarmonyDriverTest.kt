package maestro.drivers

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import maestro.device.Device
import maestro.harmony.HdcClient
import maestro.harmony.ProcessResult
import maestro.harmony.UiTestCli
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class HarmonyDriverTest {

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private val SERIAL = "TEST_SERIAL_001"

    /** Create an HdcClient that always returns success (no real process). */
    private fun fakeHdc(serial: String = SERIAL): HdcClient =
        HdcClient(serial) { ProcessResult(0, "", "") }

    /**
     * Build a HarmonyDriver with a fake HdcClient and a controlled listTargets
     * implementation so no real `hdc` binary is invoked.
     */
    private fun buildDriver(
        serial: String = SERIAL,
        connectedSerials: List<String> = listOf(serial),
    ): HarmonyDriver {
        val hdc = fakeHdc(serial)
        val uiTest = UiTestCli(hdc)
        return HarmonyDriver(
            hdc = hdc,
            uiTest = uiTest,
            listTargetsFn = { connectedSerials.map { s -> s to Device.DeviceType.REAL } },
        )
    }

    // -------------------------------------------------------------------------
    // name()
    // -------------------------------------------------------------------------

    @Test
    fun `name contains Harmony`() {
        val driver = buildDriver()
        assertThat(driver.name()).contains("Harmony")
    }

    @Test
    fun `name contains device serial`() {
        val driver = buildDriver(serial = "MY_DEVICE")
        assertThat(driver.name()).contains("MY_DEVICE")
    }

    // -------------------------------------------------------------------------
    // open() / close() / isShutdown()
    // -------------------------------------------------------------------------

    @Test
    fun `isShutdown returns true before open`() {
        val driver = buildDriver()
        assertThat(driver.isShutdown()).isTrue()
    }

    @Test
    fun `open sets driver to non-shutdown state`() {
        val driver = buildDriver()
        driver.open()
        assertThat(driver.isShutdown()).isFalse()
    }

    @Test
    fun `close sets driver to shutdown state after open`() {
        val driver = buildDriver()
        driver.open()
        driver.close()
        assertThat(driver.isShutdown()).isTrue()
    }

    @Test
    fun `open throws when serial not in list targets`() {
        val driver = buildDriver(serial = SERIAL, connectedSerials = emptyList())
        assertThrows<IllegalStateException> { driver.open() }
    }

    @Test
    fun `open throws when a different serial is connected`() {
        val driver = buildDriver(serial = SERIAL, connectedSerials = listOf("OTHER_DEVICE"))
        assertThrows<IllegalStateException> { driver.open() }
    }

    @Test
    fun `open does not issue any shell calls (no uitest start-daemon in P2)`() {
        // P0 fact: bare `uitest start-daemon` does NOT open port 8012, so open() must NOT
        // call it. This test locks that guarantee: zero hdc.shell() invocations after open().
        val hdc = mockk<HdcClient>(relaxed = true)
        every { hdc.serial } returns SERIAL
        val driver = HarmonyDriver(
            hdc = hdc,
            listTargetsFn = { listOf(SERIAL to Device.DeviceType.REAL) },
        )

        driver.open()

        verify(exactly = 0) { hdc.shell(any()) }
    }

    // -------------------------------------------------------------------------
    // capabilities()
    // -------------------------------------------------------------------------

    @Test
    fun `capabilities returns empty list`() {
        val driver = buildDriver()
        assertThat(driver.capabilities()).isEmpty()
    }

    // -------------------------------------------------------------------------
    // clearKeychain() — must NOT throw
    // -------------------------------------------------------------------------

    @Test
    fun `clearKeychain does not throw`() {
        val driver = buildDriver()
        driver.clearKeychain() // must not throw
    }

    // -------------------------------------------------------------------------
    // isUnicodeInputSupported()
    // -------------------------------------------------------------------------

    @Test
    fun `isUnicodeInputSupported returns false`() {
        val driver = buildDriver()
        assertThat(driver.isUnicodeInputSupported()).isFalse()
    }

    // -------------------------------------------------------------------------
    // Representative throwers — deferred methods
    // -------------------------------------------------------------------------

    @Test
    fun `setProxy throws UnsupportedOperationException`() {
        val driver = buildDriver()
        val ex = assertThrows<UnsupportedOperationException> { driver.setProxy("localhost", 8080) }
        assertThat(ex.message).contains("HarmonyDriver")
        assertThat(ex.message).contains("setProxy")
    }

    @Test
    fun `deviceInfo throws UnsupportedOperationException`() {
        val driver = buildDriver()
        assertThrows<UnsupportedOperationException> { driver.deviceInfo() }
    }

    @Test
    fun `tap throws UnsupportedOperationException`() {
        val driver = buildDriver()
        assertThrows<UnsupportedOperationException> { driver.tap(maestro.Point(0, 0)) }
    }

    @Test
    fun `launchApp throws UnsupportedOperationException`() {
        val driver = buildDriver()
        assertThrows<UnsupportedOperationException> { driver.launchApp("com.example", emptyMap()) }
    }

    @Test
    fun `setLocation throws UnsupportedOperationException`() {
        val driver = buildDriver()
        assertThrows<UnsupportedOperationException> { driver.setLocation(0.0, 0.0) }
    }

    @Test
    fun `takeScreenshot throws UnsupportedOperationException`() {
        val driver = buildDriver()
        val sink = mockk<okio.Sink>(relaxed = true)
        assertThrows<UnsupportedOperationException> { driver.takeScreenshot(sink, false) }
    }
}
