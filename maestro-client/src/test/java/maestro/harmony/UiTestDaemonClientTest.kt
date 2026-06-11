package maestro.harmony

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * L1/L2 unit tests for [UiTestDaemonClient].
 *
 * All tests use a [FakeDaemonConnection] (no real network) and a fake [HdcClient]
 * (no real process). They verify:
 *  - The exact JSON envelope sent for Driver.create and Driver.setDisplayRotation.
 *  - Handle extraction from the Driver.create response.
 *  - That subsequent calls include the handle as `this`.
 *  - That ensureStarted() throws a clear error when the fake never connects.
 *  - That setDisplayRotation and setDisplayRotationEnabled use the right API strings.
 *  - That getDisplaySize parses x/y correctly.
 *  - That the daemon `exception` field is surfaced as IOException.
 *  - That close() removes the port forward.
 */
class UiTestDaemonClientTest {

    // -----------------------------------------------------------------------
    // Test doubles
    // -----------------------------------------------------------------------

    /**
     * A [DaemonConnection] that returns pre-scripted response lines one by one.
     * Sent lines are captured in [sent] for assertion.
     */
    private class FakeDaemonConnection(
        private val responses: ArrayDeque<String> = ArrayDeque(),
    ) : DaemonConnection {
        val sent = mutableListOf<String>()
        var closed = false

        fun queueResponse(json: String): FakeDaemonConnection {
            responses.addLast(json)
            return this
        }

        override fun sendLine(json: String) {
            sent.add(json)
        }

        override fun readMessage(): String =
            if (responses.isEmpty()) throw IOException("no more responses queued")
            else responses.removeFirst()

        override fun close() {
            closed = true
        }
    }

    /**
     * A [DaemonConnectionFactory] that immediately returns [conn].
     */
    private fun factoryThatReturns(conn: DaemonConnection): DaemonConnectionFactory =
        DaemonConnectionFactory { _, _ -> conn }

    /**
     * A [DaemonConnectionFactory] that always throws [IOException] (simulates daemon not up).
     */
    private fun factoryThatAlwaysFails(): DaemonConnectionFactory =
        DaemonConnectionFactory { _, _ -> throw IOException("connection refused") }

    /**
     * Build a fake [HdcClient] whose runner always succeeds (no real process).
     * Invocations are recorded in [invocations] if provided.
     */
    private fun fakeHdc(
        serial: String = "FAKE_SERIAL",
        invocations: MutableList<List<String>>? = null,
    ): HdcClient =
        HdcClient(serial) { command ->
            invocations?.add(command)
            ProcessResult(0, "", "")
        }

    /**
     * Build a [UiTestDaemonClient] ready for testing with a fake connection factory.
     * The factory is pre-configured to return [conn] immediately on first connect.
     * [probeConnFactory] is set to null so the same fake factory is reused for probing.
     */
    private fun buildClient(
        conn: DaemonConnection,
        hdc: HdcClient = fakeHdc(),
    ): UiTestDaemonClient =
        UiTestDaemonClient(
            hdc = hdc,
            connFactory = factoryThatReturns(conn),
            probeConnFactory = null,
        )

    // -----------------------------------------------------------------------
    // Task 9.1 L2 — Driver.create envelope + handle parsing
    // -----------------------------------------------------------------------

    @Test
    fun `create sends exact Driver-create envelope and parses handle`() {
        val conn = FakeDaemonConnection()
            .queueResponse("""{"result":"Driver#0"}""")

        val client = buildClient(conn)
        client.ensureStarted()        // connects; no daemon shell interaction needed
        val handle = client.create()

        assertThat(handle).isEqualTo("Driver#0")

        // Verify the sent JSON envelope
        assertThat(conn.sent).hasSize(1)
        val sent = conn.sent[0]

        // Required top-level fields
        assertThat(sent).contains("\"module\":\"com.ohos.devicetest.hypiumApiHelper\"")
        assertThat(sent).contains("\"method\":\"callHypiumApi\"")
        assertThat(sent).contains("\"request_id\"")

        // params fields
        assertThat(sent).contains("\"api\":\"Driver.create\"")
        assertThat(sent).contains("\"this\":null")
        assertThat(sent).contains("\"args\":[]")
        assertThat(sent).contains("\"message_type\":\"hypium\"")
    }

    // -----------------------------------------------------------------------
    // Task 9.1 L2 — setDisplayRotation envelope includes handle as `this`
    // -----------------------------------------------------------------------

    @Test
    fun `setDisplayRotation sends this=handle and correct rotation arg`() {
        val conn = FakeDaemonConnection()
            .queueResponse("""{"result":"Driver#0"}""")   // create
            .queueResponse("""{"result":null}""")          // setDisplayRotation

        val client = buildClient(conn)
        client.ensureStarted()
        client.create()
        client.setDisplayRotation(1)

        // Second request is the setDisplayRotation call
        assertThat(conn.sent).hasSize(2)
        val rotationReq = conn.sent[1]

        assertThat(rotationReq).contains("\"api\":\"Driver.setDisplayRotation\"")
        assertThat(rotationReq).contains("\"this\":\"Driver#0\"")
        assertThat(rotationReq).contains("\"args\":[1]")
        assertThat(rotationReq).contains("\"message_type\":\"hypium\"")
    }

    // -----------------------------------------------------------------------
    // setDisplayRotationEnabled envelope
    // -----------------------------------------------------------------------

    @Test
    fun `setDisplayRotationEnabled sends true in args`() {
        val conn = FakeDaemonConnection()
            .queueResponse("""{"result":"Driver#0"}""")
            .queueResponse("""{"result":null}""")

        val client = buildClient(conn)
        client.ensureStarted()
        client.create()
        client.setDisplayRotationEnabled(true)

        val req = conn.sent[1]
        assertThat(req).contains("\"api\":\"Driver.setDisplayRotationEnabled\"")
        assertThat(req).contains("\"this\":\"Driver#0\"")
        assertThat(req).contains("\"args\":[true]")
    }

    // -----------------------------------------------------------------------
    // getDisplaySize parses x/y
    // -----------------------------------------------------------------------

    @Test
    fun `getDisplaySize parses x and y from result`() {
        val conn = FakeDaemonConnection()
            .queueResponse("""{"result":"Driver#0"}""")
            .queueResponse("""{"result":{"displayId":0,"x":2120,"y":1320}}""")

        val client = buildClient(conn)
        client.ensureStarted()
        client.create()
        val (w, h) = client.getDisplaySize()

        assertThat(w).isEqualTo(2120)
        assertThat(h).isEqualTo(1320)
    }

    // -----------------------------------------------------------------------
    // callApi surfaces daemon exception
    // -----------------------------------------------------------------------

    @Test
    fun `callApi throws IOException when response contains exception field`() {
        val conn = FakeDaemonConnection()
            .queueResponse("""{"result":"Driver#0"}""")
            .queueResponse("""{"exception":"permission denied","result":null}""")

        val client = buildClient(conn)
        client.ensureStarted()
        client.create()

        val ex = assertThrows<IOException> {
            client.setDisplayRotation(1)
        }
        assertThat(ex.message).contains("permission denied")
    }

    // -----------------------------------------------------------------------
    // Task 9.1 L2 — ensureStarted throws clear error when factory never connects
    // -----------------------------------------------------------------------

    @Test
    fun `ensureStarted throws clear error when daemon never connects`() {
        val hdcInvocations = mutableListOf<List<String>>()
        val hdc = fakeHdc(invocations = hdcInvocations)
        val client = UiTestDaemonClient(
            hdc = hdc,
            port = 8012,
            connFactory = factoryThatAlwaysFails(),
            startupTimeoutMs = 400L,   // short timeout so the test doesn't take long
            probeConnFactory = null,   // reuse connFactory (which always fails) for probing too
        )
        val ex = assertThrows<IllegalStateException> {
            client.ensureStarted()
        }

        assertThat(ex.message).contains("uitest daemon did not start on port 8012")
        assertThat(ex.message).contains("device needs the uitest agent deployed")
        assertThat(ex.message).contains("docs/harmonyos.md")
    }

    // -----------------------------------------------------------------------
    // callApi before ensureStarted throws IllegalStateException
    // -----------------------------------------------------------------------

    @Test
    fun `callApi before ensureStarted throws IllegalStateException`() {
        val conn = FakeDaemonConnection()
        val client = buildClient(conn)
        // Do NOT call ensureStarted — both connection and handle are null

        val ex = assertThrows<IllegalStateException> {
            client.setDisplayRotation(0)
        }
        // The error mentions either create() or ensureStarted() depending on which null check fires first
        assertThat(ex.message).isNotNull()
        assertThat(ex.message!!.lowercase()).containsMatch("create|ensurestarted")
    }

    // -----------------------------------------------------------------------
    // close removes port forward
    // -----------------------------------------------------------------------

    @Test
    fun `close calls killForward`() {
        val hdcInvocations = mutableListOf<List<String>>()
        val hdc = fakeHdc(invocations = hdcInvocations)
        val conn = FakeDaemonConnection()
            .queueResponse("""{"result":"Driver#0"}""")

        val client = UiTestDaemonClient(
            hdc = hdc,
            connFactory = factoryThatReturns(conn),
            probeConnFactory = null,
        )
        client.ensureStarted()
        client.create()
        client.close()

        // One of the recorded hdc invocations must be the fport rm command
        val fportRm = hdcInvocations.any { args ->
            args.any { it.contains("rm") } && args.any { it.contains("tcp:8012") }
        }
        assertThat(fportRm).isTrue()
    }

    // -----------------------------------------------------------------------
    // JSON shape — compact (no spaces), ensure_ascii equivalent (passthrough)
    // -----------------------------------------------------------------------

    @Test
    fun `request JSON is compact (no unnecessary whitespace around colons or commas)`() {
        val conn = FakeDaemonConnection()
            .queueResponse("""{"result":"Driver#0"}""")

        val client = buildClient(conn)
        client.ensureStarted()
        client.create()

        val sent = conn.sent[0]
        // Compact JSON must not have `: ` or `, ` sequences
        assertThat(sent).doesNotContain(": ")
        assertThat(sent).doesNotContain(", ")
    }

    // -----------------------------------------------------------------------
    // Multiple rotation values map correctly
    // -----------------------------------------------------------------------

    @Test
    fun `setDisplayRotation with rotation=3 sends args with value 3`() {
        val conn = FakeDaemonConnection()
            .queueResponse("""{"result":"Driver#0"}""")
            .queueResponse("""{"result":null}""")

        val client = buildClient(conn)
        client.ensureStarted()
        client.create()
        client.setDisplayRotation(3)

        assertThat(conn.sent[1]).contains("\"args\":[3]")
    }

    // -----------------------------------------------------------------------
    // Protocol framing — TcpDaemonConnection reads a complete JSON message even
    // when the daemon does NOT newline-terminate its response and the bytes
    // arrive split across multiple reads (regression: real device 56T0225315000402,
    // uitest agent v1.1.0). Also verifies the request is sent with exactly one '\n'.
    // -----------------------------------------------------------------------

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    fun `TcpDaemonConnection reads unterminated JSON arriving in split chunks`() {
        ServerSocket(0).use { server ->
            // Server side: accept one client, read the request line, then write the
            // response WITHOUT a trailing newline, deliberately split into two chunks.
            val serverThread = Thread {
                server.accept().use { peer ->
                    val input = peer.getInputStream()
                    val output = peer.getOutputStream()

                    // Read the request until its '\n' terminator.
                    val requestBytes = ArrayList<Byte>()
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        requestBytes.add(b.toByte())
                        if (b == '\n'.code) break
                    }
                    // Stash what the server received so the test can assert on it.
                    receivedRequest = String(requestBytes.toByteArray(), StandardCharsets.UTF_8)

                    // Write the response WITHOUT a newline, in two split chunks.
                    output.write("""{"result":"Dri""".toByteArray(StandardCharsets.UTF_8))
                    output.flush()
                    Thread.sleep(50)
                    output.write("""ver#0"}""".toByteArray(StandardCharsets.UTF_8))
                    output.flush()

                    // Keep the connection open briefly so the client reads before EOF.
                    Thread.sleep(200)
                }
            }
            serverThread.isDaemon = true
            serverThread.start()

            val socket = Socket("127.0.0.1", server.localPort).also { it.soTimeout = 5_000 }
            val conn = TcpDaemonConnection(socket)
            try {
                conn.sendLine("""{"module":"x","method":"callHypiumApi"}""")
                val message = conn.readMessage()

                // The full JSON message is returned despite no terminating newline.
                assertThat(message).isEqualTo("""{"result":"Driver#0"}""")
            } finally {
                conn.close()
            }
            serverThread.join(2_000)

            // The request reached the server with exactly one trailing '\n'.
            val req = receivedRequest
            assertThat(req).isNotNull()
            assertThat(req!!.endsWith("\n")).isTrue()
            assertThat(req.count { it == '\n' }).isEqualTo(1)
        }
    }

    /** Captures the raw request bytes the server side received (set on the server thread). */
    @Volatile
    private var receivedRequest: String? = null
}
