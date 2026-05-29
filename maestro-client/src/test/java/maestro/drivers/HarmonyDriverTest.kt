package maestro.drivers

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import maestro.Capability
import maestro.device.Device
import maestro.device.Platform
import maestro.harmony.HdcClient
import maestro.harmony.ProcessResult
import maestro.harmony.UiTestCli
import okio.Buffer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class HarmonyDriverTest {

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private val SERIAL = "TEST_SERIAL_001"

    /** The fixture JSON shipped with the test resources. */
    private val fixtureJson: String by lazy {
        this::class.java.getResource("/harmony/hierarchy-sample.json")!!.readText()
    }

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

    /**
     * Build a HarmonyDriver whose [UiTestCli] is fully mocked so no real hdc is invoked.
     * [dumpLayoutJson] is returned by [UiTestCli.dumpLayout]; [screenCapBytes] by [UiTestCli.screenCap];
     * [dumpLayoutPerWindowJson] is returned by [UiTestCli.dumpLayoutPerWindow].
     */
    private fun buildDriverWithMockUiTest(
        serial: String = SERIAL,
        connectedSerials: List<String> = listOf(serial),
        dumpLayoutJson: String = fixtureJson,
        screenCapBytes: ByteArray = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47),
        dumpLayoutPerWindowJson: String = "[]",
    ): HarmonyDriver {
        val hdc = fakeHdc(serial)
        val uiTest = mockk<UiTestCli>(relaxed = true)
        every { uiTest.dumpLayout() } returns dumpLayoutJson
        every { uiTest.screenCap() } returns screenCapBytes
        every { uiTest.dumpLayoutPerWindow() } returns dumpLayoutPerWindowJson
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
    fun `capabilities includes FAST_HIERARCHY`() {
        val driver = buildDriver()
        assertThat(driver.capabilities()).contains(Capability.FAST_HIERARCHY)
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
    // Task 7.2 — GAP methods: consolidated "no silent no-op" contract test
    // -------------------------------------------------------------------------

    /**
     * Every method confirmed as a GAP (no HarmonyOS hdc-shell mechanism) MUST throw
     * [UnsupportedOperationException] — never silently no-op. This test locks that contract
     * for all nine gap methods: setLocation, setOrientation, setProxy, resetProxy,
     * setAirplaneMode, isAirplaneModeEnabled, startScreenRecording, addMedia, and
     * setPermissions with a NON-EMPTY map (a real grant request).
     *
     * Note: setPermissions with an EMPTY map is a deliberate no-op (see the separate test below).
     */
    @Test
    fun `all GAP methods throw UnsupportedOperationException`() {
        val driver = buildDriverWithMockUiTest()

        assertThrows<UnsupportedOperationException> { driver.setLocation(0.0, 0.0) }
        assertThrows<UnsupportedOperationException> {
            driver.setOrientation(maestro.device.DeviceOrientation.LANDSCAPE_LEFT)
        }
        assertThrows<UnsupportedOperationException> { driver.setProxy("localhost", 8080) }
        assertThrows<UnsupportedOperationException> { driver.resetProxy() }
        assertThrows<UnsupportedOperationException> { driver.setAirplaneMode(true) }
        assertThrows<UnsupportedOperationException> { driver.isAirplaneModeEnabled() }
        assertThrows<UnsupportedOperationException> {
            driver.startScreenRecording(okio.Buffer())
        }
        // setPermissions with a NON-EMPTY map (real grant request) must throw
        assertThrows<UnsupportedOperationException> {
            driver.setPermissions("com.example", mapOf("ohos.permission.CAMERA" to "allow"))
        }
        assertThrows<UnsupportedOperationException> {
            driver.addMedia(listOf(java.io.File("/tmp/test.jpg")))
        }
    }

    /**
     * setPermissions with an EMPTY map must be a no-op (not throw).
     * Users commonly pass `permissions: {}` in a flow to skip the grant step on HarmonyOS.
     * See docs/harmonyos.md and the permissions: {} guidance.
     */
    @Test
    fun `setPermissions with empty map is a no-op and does not throw`() {
        val driver = buildDriverWithMockUiTest()
        // must not throw — empty map means "skip permissions"
        driver.setPermissions("com.example", emptyMap())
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
    fun `tap delegates to uiInputClick (P5)`() {
        val driver = buildDriverWithMockUiTest()
        driver.tap(maestro.Point(100, 200))
        // no exception means implemented; L2 coverage is in HarmonyDriverInputTest
    }

    @Test
    fun `launchApp is implemented in P6 (does not throw UnsupportedOperationException)`() {
        // launchApp is now implemented (P6). The fakeHdc returns "" for any shell call,
        // which causes HarmonyAppManager to throw IllegalArgumentException (bad JSON) — not
        // UnsupportedOperationException. Verify that the P7-style stub is NOT being used.
        val driver = buildDriver()
        val ex = assertThrows<IllegalArgumentException> { driver.launchApp("com.example", emptyMap()) }
        assertThat(ex).isNotInstanceOf(UnsupportedOperationException::class.java)
    }

    @Test
    fun `setLocation throws UnsupportedOperationException`() {
        val driver = buildDriver()
        assertThrows<UnsupportedOperationException> { driver.setLocation(0.0, 0.0) }
    }

    // -------------------------------------------------------------------------
    // Task 7.1 — isKeyboardVisible()
    // -------------------------------------------------------------------------

    @Test
    fun `isKeyboardVisible returns true when per-window JSON contains IME bundleName`() {
        val imeJson = """
            [
              {"bundleName":"com.example.app","children":[]},
              {"bundleName":"com.huawei.hmos.inputmethod","children":[]}
            ]
        """.trimIndent()
        val driver = buildDriverWithMockUiTest(dumpLayoutPerWindowJson = imeJson)
        assertThat(driver.isKeyboardVisible()).isTrue()
    }

    @Test
    fun `isKeyboardVisible returns false when per-window JSON does not contain IME bundleName`() {
        val noImeJson = """
            [
              {"bundleName":"com.example.app","children":[]}
            ]
        """.trimIndent()
        val driver = buildDriverWithMockUiTest(dumpLayoutPerWindowJson = noImeJson)
        assertThat(driver.isKeyboardVisible()).isFalse()
    }

    @Test
    fun `isKeyboardVisible returns false for empty window array`() {
        val driver = buildDriverWithMockUiTest(dumpLayoutPerWindowJson = "[]")
        assertThat(driver.isKeyboardVisible()).isFalse()
    }

    @Test
    fun `isKeyboardVisible calls dumpLayoutPerWindow not dumpLayout`() {
        val hdc = fakeHdc(SERIAL)
        val uiTest = mockk<UiTestCli>(relaxed = true)
        every { uiTest.dumpLayoutPerWindow() } returns "[]"
        val driver = HarmonyDriver(
            hdc = hdc,
            uiTest = uiTest,
            listTargetsFn = { listOf(SERIAL to Device.DeviceType.REAL) },
        )

        driver.isKeyboardVisible()

        verify(exactly = 1) { uiTest.dumpLayoutPerWindow() }
        verify(exactly = 0) { uiTest.dumpLayout() }
    }

    // -------------------------------------------------------------------------
    // Task 3.2 — contentDescriptor()
    // -------------------------------------------------------------------------

    @Test
    fun `contentDescriptor parses fixture and returns tree with expected node`() {
        val driver = buildDriverWithMockUiTest()
        val tree = driver.contentDescriptor(excludeKeyboardElements = false)
        val node = tree.aggregate().first { it.attributes["text"] == "卓易通" }
        assertThat(node.attributes["resource-id"])
            .isEqualTo("AppName_text__卓易通_mp53y50um9lege1p81e")
        assertThat(node.attributes["bounds"]).isEqualTo("[300,690][433,732]")
        assertThat(node.attributes["class"]).isEqualTo("Text")
    }

    @Test
    fun `contentDescriptor with excludeKeyboardElements=false returns same tree`() {
        val driver = buildDriverWithMockUiTest()
        val tree = driver.contentDescriptor(excludeKeyboardElements = false)
        assertThat(tree.aggregate()).isNotEmpty()
    }

    @Test
    fun `contentDescriptor with excludeKeyboardElements=true returns non-null tree`() {
        val driver = buildDriverWithMockUiTest()
        val tree = driver.contentDescriptor(excludeKeyboardElements = true)
        assertThat(tree).isNotNull()
        assertThat(tree.aggregate()).isNotEmpty()
    }

    // -------------------------------------------------------------------------
    // Task 3.3 — takeScreenshot()
    // -------------------------------------------------------------------------

    @Test
    fun `takeScreenshot writes screenCap bytes to sink`() {
        val expectedBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x01, 0x02, 0x03)
        val driver = buildDriverWithMockUiTest(screenCapBytes = expectedBytes)

        val buffer = Buffer()
        driver.takeScreenshot(buffer, compressed = false)

        assertThat(buffer.readByteArray()).isEqualTo(expectedBytes)
    }

    @Test
    fun `takeScreenshot compressed=true still writes bytes`() {
        val expectedBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val driver = buildDriverWithMockUiTest(screenCapBytes = expectedBytes)

        val buffer = Buffer()
        driver.takeScreenshot(buffer, compressed = true)

        assertThat(buffer.readByteArray()).isEqualTo(expectedBytes)
    }

    // -------------------------------------------------------------------------
    // Task 3.3 — deviceInfo()
    // -------------------------------------------------------------------------

    @Test
    fun `deviceInfo returns HARMONY platform with correct dimensions from fixture`() {
        val driver = buildDriverWithMockUiTest()
        val info = driver.deviceInfo()

        assertThat(info.platform).isEqualTo(Platform.HARMONY)
        // Fixture root bounds: "[0,0][1320,2120]"
        assertThat(info.widthPixels).isEqualTo(1320)
        assertThat(info.heightPixels).isEqualTo(2120)
        assertThat(info.widthGrid).isEqualTo(1320)
        assertThat(info.heightGrid).isEqualTo(2120)
    }

    @Test
    fun `deviceInfo parses non-zero-origin bounds correctly`() {
        val customJson = """
            {
              "attributes": {
                "bounds": "[100,200][500,900]",
                "text": "", "type": "", "id": "", "key": "", "description": "",
                "clickable": "", "enabled": "", "focused": "", "checked": "",
                "selected": "", "scrollable": ""
              },
              "children": []
            }
        """.trimIndent()
        val driver = buildDriverWithMockUiTest(dumpLayoutJson = customJson)
        val info = driver.deviceInfo()

        assertThat(info.widthPixels).isEqualTo(400)   // 500-100
        assertThat(info.heightPixels).isEqualTo(700)  // 900-200
    }
}
