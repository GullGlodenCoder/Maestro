package maestro.drivers

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import maestro.ScreenRecording
import maestro.device.Device
import maestro.device.DeviceOrientation
import maestro.harmony.DaemonConnection
import maestro.harmony.DaemonConnectionFactory
import maestro.harmony.HdcClient
import maestro.harmony.ProcessResult
import maestro.harmony.UiTestDaemonClient
import okio.Buffer
import okio.Sink
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

/**
 * Task 9.2 — L2 unit tests for [HarmonyDriver.setOrientation].
 *
 * All tests inject a [UiTestDaemonClient] with a fake [DaemonConnection] so no
 * real device, socket, or shell process is needed. They verify:
 *  - PORTRAIT → rotation 0
 *  - LANDSCAPE_LEFT → rotation 1
 *  - UPSIDE_DOWN → rotation 2
 *  - LANDSCAPE_RIGHT → rotation 3
 *  - [setDisplayRotationEnabled](true) is always called before [setDisplayRotation]
 *  - The daemon is reused across multiple [setOrientation] calls (lazy init).
 *  - [HarmonyDriver.close] tears down the daemon.
 *  - A daemon that never starts propagates the clear error (not UnsupportedOperationException).
 */
class HarmonyDriverOrientationTest {

    private val SERIAL = "TEST_ORIENTATION_001"

    // -----------------------------------------------------------------------
    // Test doubles
    // -----------------------------------------------------------------------

    /**
     * A [DaemonConnection] that records every sent line and returns pre-scripted responses.
     */
    private class RecordingConnection(
        private val responses: ArrayDeque<String> = ArrayDeque(),
    ) : DaemonConnection {
        val sent = mutableListOf<String>()

        fun queue(vararg json: String): RecordingConnection {
            json.forEach { responses.addLast(it) }
            return this
        }

        override fun sendLine(json: String) {
            sent.add(json)
        }

        override fun readMessage(): String =
            if (responses.isEmpty()) throw IOException("no more queued responses")
            else responses.removeFirst()

        override fun close() {}
    }

    /**
     * Build a fake [HdcClient] that always succeeds without spawning real processes.
     */
    private fun fakeHdc(): HdcClient =
        HdcClient(SERIAL) { ProcessResult(0, "", "") }

    /**
     * Build a [UiTestDaemonClient] whose connection is the supplied [conn].
     */
    private fun buildDaemonClient(conn: DaemonConnection): UiTestDaemonClient {
        val hdc = fakeHdc()
        return UiTestDaemonClient(
            hdc = hdc,
            connFactory = DaemonConnectionFactory { _, _ -> conn },
            startupTimeoutMs = 500L,
            probeConnFactory = null,   // reuse connFactory (the fake) for probing
        )
    }

    /**
     * Build a [HarmonyDriver] that uses [daemonClient] for orientation operations.
     * The [daemonClient] is pre-started (connection already open) — the driver's lazy
     * init must still call [UiTestDaemonClient.ensureStarted] and [UiTestDaemonClient.create],
     * so we queue the create response inside [conn] before building.
     */
    private fun buildDriver(
        conn: RecordingConnection,
        daemonClient: UiTestDaemonClient = buildDaemonClient(conn),
    ): HarmonyDriver {
        return HarmonyDriver(
            hdc = fakeHdc(),
            uiTest = mockk(relaxed = true),
            listTargetsFn = { listOf(SERIAL to Device.DeviceType.REAL) },
            daemonFactory = { daemonClient },
        )
    }

    // -----------------------------------------------------------------------
    // Helper to extract the setDisplayRotation args value from a sent JSON string.
    // -----------------------------------------------------------------------

    private fun extractRotationArg(json: String): Int? {
        // JSON looks like: {...,"args":[N],...}
        val match = Regex(""""args":\[(\d+)]""").find(json)
        return match?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun isSetDisplayRotationEnabled(json: String): Boolean =
        json.contains("\"Driver.setDisplayRotationEnabled\"")

    private fun isSetDisplayRotation(json: String): Boolean =
        json.contains("\"Driver.setDisplayRotation\"") &&
            !json.contains("setDisplayRotationEnabled")

    // -----------------------------------------------------------------------
    // PORTRAIT → rotation 0
    // -----------------------------------------------------------------------

    @Test
    fun `setOrientation PORTRAIT sends rotation 0`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",   // create
            """{"result":null}""",          // setDisplayRotationEnabled
            """{"result":null}""",          // setDisplayRotation
        )
        val driver = buildDriver(conn)
        driver.setOrientation(DeviceOrientation.PORTRAIT)

        val rotationCall = conn.sent.first { isSetDisplayRotation(it) }
        assertThat(extractRotationArg(rotationCall)).isEqualTo(0)
    }

    // -----------------------------------------------------------------------
    // LANDSCAPE_LEFT → rotation 1
    // -----------------------------------------------------------------------

    @Test
    fun `setOrientation LANDSCAPE_LEFT sends rotation 1`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",
            """{"result":null}""",
            """{"result":null}""",
        )
        val driver = buildDriver(conn)
        driver.setOrientation(DeviceOrientation.LANDSCAPE_LEFT)

        val rotationCall = conn.sent.first { isSetDisplayRotation(it) }
        assertThat(extractRotationArg(rotationCall)).isEqualTo(1)
    }

    // -----------------------------------------------------------------------
    // UPSIDE_DOWN → rotation 2
    // -----------------------------------------------------------------------

    @Test
    fun `setOrientation UPSIDE_DOWN sends rotation 2`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",
            """{"result":null}""",
            """{"result":null}""",
        )
        val driver = buildDriver(conn)
        driver.setOrientation(DeviceOrientation.UPSIDE_DOWN)

        val rotationCall = conn.sent.first { isSetDisplayRotation(it) }
        assertThat(extractRotationArg(rotationCall)).isEqualTo(2)
    }

    // -----------------------------------------------------------------------
    // LANDSCAPE_RIGHT → rotation 3
    // -----------------------------------------------------------------------

    @Test
    fun `setOrientation LANDSCAPE_RIGHT sends rotation 3`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",
            """{"result":null}""",
            """{"result":null}""",
        )
        val driver = buildDriver(conn)
        driver.setOrientation(DeviceOrientation.LANDSCAPE_RIGHT)

        val rotationCall = conn.sent.first { isSetDisplayRotation(it) }
        assertThat(extractRotationArg(rotationCall)).isEqualTo(3)
    }

    // -----------------------------------------------------------------------
    // setDisplayRotationEnabled(true) is called before setDisplayRotation
    // -----------------------------------------------------------------------

    @Test
    fun `setDisplayRotationEnabled true is called before setDisplayRotation`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",
            """{"result":null}""",
            """{"result":null}""",
        )
        val driver = buildDriver(conn)
        driver.setOrientation(DeviceOrientation.LANDSCAPE_LEFT)

        // Verify ordering: enabled call before rotation call
        val enabledIdx = conn.sent.indexOfFirst { isSetDisplayRotationEnabled(it) }
        val rotationIdx = conn.sent.indexOfFirst { isSetDisplayRotation(it) }

        assertThat(enabledIdx).isAtLeast(0)
        assertThat(rotationIdx).isAtLeast(0)
        assertThat(enabledIdx).isLessThan(rotationIdx)

        // Verify enabled=true
        val enabledCall = conn.sent[enabledIdx]
        assertThat(enabledCall).contains("\"args\":[true]")
    }

    // -----------------------------------------------------------------------
    // Daemon is reused across multiple setOrientation calls (lazy init once)
    // -----------------------------------------------------------------------

    @Test
    fun `daemon is initialized once and reused on repeated setOrientation calls`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",   // create (only once)
            """{"result":null}""",          // setDisplayRotationEnabled (call 1)
            """{"result":null}""",          // setDisplayRotation (call 1)
            """{"result":null}""",          // setDisplayRotationEnabled (call 2)
            """{"result":null}""",          // setDisplayRotation (call 2)
        )
        val driver = buildDriver(conn)

        driver.setOrientation(DeviceOrientation.PORTRAIT)
        driver.setOrientation(DeviceOrientation.LANDSCAPE_LEFT)

        // Driver.create must appear exactly once in the sent messages
        val createCount = conn.sent.count { it.contains("\"Driver.create\"") }
        assertThat(createCount).isEqualTo(1)

        // There should be two setDisplayRotation calls (one per setOrientation invocation)
        val rotationCalls = conn.sent.filter { isSetDisplayRotation(it) }
        assertThat(rotationCalls).hasSize(2)
        assertThat(extractRotationArg(rotationCalls[0])).isEqualTo(0) // PORTRAIT
        assertThat(extractRotationArg(rotationCalls[1])).isEqualTo(1) // LANDSCAPE_LEFT
    }

    // -----------------------------------------------------------------------
    // close() tears down the daemon and allows re-init on next call
    // -----------------------------------------------------------------------

    @Test
    fun `close tears down daemon connection`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",
            """{"result":null}""",
            """{"result":null}""",
        )
        val driver = buildDriver(conn)
        driver.setOrientation(DeviceOrientation.PORTRAIT)

        // close() must not throw
        driver.close()
        // After close the driver reports shutdown
        assertThat(driver.isShutdown()).isTrue()
    }

    // -----------------------------------------------------------------------
    // Daemon never starts → clear error propagates (not UnsupportedOperationException)
    // -----------------------------------------------------------------------

    @Test
    fun `setOrientation propagates clear error when daemon never starts`() {
        val hdc = fakeHdc()
        // daemonFactory returns a client that always fails to connect
        val failingFactory: () -> UiTestDaemonClient = {
            UiTestDaemonClient(
                hdc = hdc,
                connFactory = DaemonConnectionFactory { _, _ -> throw IOException("connection refused") },
                startupTimeoutMs = 300L,
                probeConnFactory = null,   // reuse connFactory (always fails) for probing
            )
        }
        val driver = HarmonyDriver(
            hdc = hdc,
            uiTest = mockk(relaxed = true),
            listTargetsFn = { listOf(SERIAL to Device.DeviceType.REAL) },
            daemonFactory = failingFactory,
        )

        // Must throw IllegalStateException with the actionable message — NOT UnsupportedOperationException
        val ex = assertThrows<IllegalStateException> {
            driver.setOrientation(DeviceOrientation.PORTRAIT)
        }
        assertThat(ex).isNotInstanceOf(UnsupportedOperationException::class.java)
        assertThat(ex.message).contains("uitest daemon did not start")
        assertThat(ex.message).contains("docs/harmonyos.md")
    }

    // -----------------------------------------------------------------------
    // startScreenRecording — brings up the daemon and delegates to the factory
    // -----------------------------------------------------------------------

    /** A no-op [ScreenRecording] for tests; records whether it was closed. */
    private class NoopRecording : ScreenRecording {
        var closed = false
        override fun close() {
            closed = true
        }
    }

    @Test
    fun `startScreenRecording brings up the daemon and returns the factory recording`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",   // create probe (ensureStarted)
        )
        var daemonFactoryInvocations = 0
        val daemonClient = buildDaemonClient(conn)
        val recording = NoopRecording()
        var recordingFactoryInvocations = 0
        var lastSink: Sink? = null

        val driver = HarmonyDriver(
            hdc = fakeHdc(),
            uiTest = mockk(relaxed = true),
            listTargetsFn = { listOf(SERIAL to Device.DeviceType.REAL) },
            daemonFactory = {
                daemonFactoryInvocations++
                daemonClient
            },
            screenRecordingFactory = { out ->
                recordingFactoryInvocations++
                lastSink = out
                recording
            },
        )
        driver.open()

        val sink = Buffer()
        val returned = driver.startScreenRecording(sink)

        // The daemon was brought up (factory invoked) and the create handshake ran.
        assertThat(daemonFactoryInvocations).isEqualTo(1)
        assertThat(conn.sent.count { it.contains("\"Driver.create\"") }).isEqualTo(1)
        // The screen-recording factory was invoked with the caller's sink and its result returned.
        assertThat(recordingFactoryInvocations).isEqualTo(1)
        assertThat(lastSink).isSameInstanceAs(sink)
        assertThat(returned).isSameInstanceAs(recording)
    }

    @Test
    fun `startScreenRecording reuses the daemon but invokes the recording factory each time`() {
        val conn = RecordingConnection().queue(
            """{"result":"Driver#0"}""",   // create probe (only once)
        )
        var daemonFactoryInvocations = 0
        val daemonClient = buildDaemonClient(conn)
        var recordingFactoryInvocations = 0

        val driver = HarmonyDriver(
            hdc = fakeHdc(),
            uiTest = mockk(relaxed = true),
            listTargetsFn = { listOf(SERIAL to Device.DeviceType.REAL) },
            daemonFactory = {
                daemonFactoryInvocations++
                daemonClient
            },
            screenRecordingFactory = {
                recordingFactoryInvocations++
                NoopRecording()
            },
        )
        driver.open()

        driver.startScreenRecording(Buffer())
        driver.startScreenRecording(Buffer())

        // Daemon brought up exactly once (reused on the second call) …
        assertThat(daemonFactoryInvocations).isEqualTo(1)
        assertThat(conn.sent.count { it.contains("\"Driver.create\"") }).isEqualTo(1)
        // … but the recording factory runs for every invocation.
        assertThat(recordingFactoryInvocations).isEqualTo(2)
    }
}
