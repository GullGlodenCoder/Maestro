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

package maestro.harmony

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.slf4j.LoggerFactory
import java.io.IOException
import java.net.Socket

// -----------------------------------------------------------------------
// Connection seam — keep I/O in one place so unit tests can inject a fake
// -----------------------------------------------------------------------

/** A single bidirectional channel to the uitest daemon. */
interface DaemonConnection {
    /**
     * Send one request as a single line. Requests MUST be `\n`-terminated; the
     * daemon uses the newline as the request delimiter.
     */
    fun sendLine(json: String)

    /**
     * Read ONE complete JSON message from the daemon, however the bytes arrive.
     *
     * IMPORTANT: the HarmonyOS uitest daemon does NOT newline-terminate its
     * responses (verified on real devices against uitest agent v1.1.0). A
     * `callHypiumApi` request returns exactly `{"result":"Driver#0"}` with no
     * trailing newline. Implementations must therefore frame on "the buffer is
     * now a complete JSON value", not on a line terminator — blocking on a
     * newline that never comes is what previously made the daemon look dead.
     */
    fun readMessage(): String

    fun close()
}

/** Factory that opens a [DaemonConnection] to [host]:[port]. */
fun interface DaemonConnectionFactory {
    fun connect(host: String, port: Int): DaemonConnection
}

/** Production TCP socket implementation. Internal so [UiTestDaemonClient] can use it directly. */
internal class TcpDaemonConnection(private val socket: Socket) : DaemonConnection {
    private val output = socket.getOutputStream()
    private val input = socket.getInputStream()

    override fun sendLine(json: String) {
        // Write the request with an explicit "\n" terminator and flush. We avoid
        // PrintWriter.println here because it emits the platform line separator
        // ("\r\n" on Windows); the daemon expects exactly one "\n".
        output.write((json + "\n").toByteArray(Charsets.UTF_8))
        output.flush()
    }

    override fun readMessage(): String {
        // The daemon does not terminate responses with a newline, so we cannot
        // use readLine(). Instead accumulate raw chunks until the buffer parses
        // as a complete JSON value. The socket's soTimeout still bounds a stall
        // mid-message (SocketTimeoutException propagates, same as before).
        val buf = ByteArray(READ_BUFFER_SIZE)
        val acc = StringBuilder()
        while (true) {
            val n = input.read(buf)
            if (n == -1) {
                if (acc.isEmpty()) throw IOException("uitest daemon closed the connection unexpectedly")
                return acc.toString()
            }
            acc.append(String(buf, 0, n, Charsets.UTF_8))
            val candidate = acc.toString().trim()
            if (candidate.isNotEmpty() && isCompleteJson(candidate)) return candidate
        }
    }

    override fun close() {
        runCatching { socket.close() }
    }

    private companion object {
        private const val READ_BUFFER_SIZE = 64 * 1024
        private val MAPPER: ObjectMapper = jacksonObjectMapper()

        /** True if [text] parses as a complete JSON value. */
        private fun isCompleteJson(text: String): Boolean =
            runCatching { MAPPER.readTree(text) }.isSuccess
    }
}

// -----------------------------------------------------------------------
// Main client
// -----------------------------------------------------------------------

/**
 * Kotlin client for the HarmonyOS uitest daemon that listens on TCP port [port].
 *
 * The daemon speaks a JSON protocol (`callHypiumApi` envelope) documented in
 * `docs/superpowers/plans/harmony-daemon-facts.md`. Requests are `\n`-terminated,
 * but responses are NOT newline-terminated — see [DaemonConnection.readMessage].
 *
 * ### Design
 * - All network I/O is channelled through [DaemonConnectionFactory] so the class
 *   is fully unit-testable without a real socket.
 * - [ensureStarted] brings the daemon up on the device and establishes the port
 *   forward; [create] performs the mandatory `Driver.create` handshake.
 * - The daemon/forward lifecycle must be closed by calling [close].
 *
 * ### Agent requirement
 * `uitest start-daemon` on-device relies on a native `agent.so` at
 * `/data/local/tmp/agent.so`. Maestro does NOT vendor that binary (see
 * `docs/harmonyos.md` for the reasoning and setup guide).
 *
 * @param hdc          Client for the target HarmonyOS device.
 * @param port         TCP port the daemon listens on (default 8012).
 * @param connFactory  Factory used to open connections; defaults to a real TCP socket.
 */
class UiTestDaemonClient(
    private val hdc: HdcClient,
    val port: Int = 8012,
    /**
     * Factory for creating the **live session** connection (after startup is confirmed).
     * The default opens a TCP socket with [SESSION_READ_TIMEOUT_MS] read timeout.
     * Unit tests inject a factory that returns a fake connection.
     */
    private val connFactory: DaemonConnectionFactory = DaemonConnectionFactory { host, p ->
        val socket = Socket(host, p).also { it.soTimeout = SESSION_READ_TIMEOUT_MS.toInt() }
        TcpDaemonConnection(socket)
    },
    /** Maximum time in ms to wait for the daemon to start accepting connections. */
    private val startupTimeoutMs: Long = 10_000L,
    /**
     * Factory for **startup probe** connections (used inside [ensureStarted]).
     * Defaults to a TCP socket with a short [PROBE_READ_TIMEOUT_MS] timeout so
     * the probe fails fast and retries. Unit tests reuse [connFactory] here so
     * fake connections are used end-to-end.
     *
     * Set to `null` to use [connFactory] for probing (as unit tests do).
     */
    private val probeConnFactory: DaemonConnectionFactory? = DaemonConnectionFactory { host, p ->
        val socket = Socket(host, p).also { it.soTimeout = PROBE_READ_TIMEOUT_MS.toInt() }
        TcpDaemonConnection(socket)
    },
) {
    private val mapper = jacksonObjectMapper()
    private var connection: DaemonConnection? = null
    private var driverHandle: String? = null

    // -----------------------------------------------------------------------
    // Lifecycle
    // -----------------------------------------------------------------------

    /**
     * Start the uitest daemon on the device (if not already running) and set up
     * the port forward, then poll until the daemon is fully ready to serve requests.
     *
     * "Ready" means a TCP connection can be opened AND a `Driver.create` request
     * receives a valid handle response (not a connection-reset). The agent.so inside
     * the daemon may take ~2 s to finish dlopen after the port first becomes reachable,
     * so polling at TCP-connect level alone is not sufficient.
     *
     * The call is idempotent: if the daemon is already up and the port forward
     * already exists, the shell/forward calls are harmless no-ops.
     *
     * @throws IllegalStateException if the daemon does not respond within [startupTimeoutMs].
     */
    fun ensureStarted() {
        LOGGER.info("UiTestDaemonClient: starting daemon on device '${hdc.serial}' port $port")

        // 1. Start the daemon in the background.
        //    `uitest start-daemon singleness` opens TCP port 8012 via agent.so.
        //    If another instance is already running on port 8012, the new one may not
        //    bind successfully. We handle this by:
        //    (a) First attempt to connect and probe immediately (in-process daemon case).
        //    (b) If that fails, start a fresh daemon (cold-start case).
        //    The kill+restart cycle is deferred to the probe-retry loop below.
        try {
            hdc.shell("uitest start-daemon singleness > /dev/null 2>&1 &")
        } catch (_: IOException) {
            // The shell command itself may fail on some device configurations; ignore.
        }

        // 2. Forward the port.
        //    Remove any stale forward first (best-effort), then re-create. This avoids
        //    stale fport entries left over from a previous daemon that was killed.
        runCatching { hdc.killForward(port, port) }   // ignore error if no rule exists
        try {
            hdc.forward(port, port)
        } catch (e: IOException) {
            LOGGER.warn("UiTestDaemonClient: fport $port setup failed: ${e.message}")
        }

        // 3. Poll until the daemon is fully ready (accepts TCP + responds to Driver.create).
        //    The daemon may accept TCP connections ~200 ms before agent.so finishes loading,
        //    so we use a create-probe as the readiness signal.
        //    Each probe uses connFactory with a short socket read timeout so we can retry
        //    multiple times within startupTimeoutMs if the daemon is still loading.
        val deadlineMs = System.currentTimeMillis() + startupTimeoutMs
        var lastError: Exception? = null
        while (System.currentTimeMillis() < deadlineMs) {
            var probeConn: DaemonConnection? = null
            try {
                // Use probeConnFactory (short timeout) for probes; fall back to connFactory
                // when probeConnFactory is null (unit tests inject null to reuse the fake).
                probeConn = (probeConnFactory ?: connFactory).connect("127.0.0.1", port)
                // Probe: send Driver.create and read the handle. If the agent is not yet
                // loaded the daemon will send a connection-reset or time out; we catch and retry.
                val probeHandle = probeCreate(probeConn)
                // Success: store the connection and the pre-validated handle.
                connection = probeConn
                driverHandle = probeHandle
                LOGGER.info("UiTestDaemonClient: daemon ready on port $port, handle='$probeHandle'")
                return
            } catch (e: Exception) {
                LOGGER.debug("UiTestDaemonClient: probe failed (${e.javaClass.simpleName}: ${e.message}), retrying…")
                lastError = e
                runCatching { probeConn?.close() }
                Thread.sleep(POLL_INTERVAL_MS)
            }
        }

        throw IllegalStateException(
            "HarmonyOS uitest daemon did not start on port $port — the device needs the uitest " +
                "agent deployed. Run `maestro harmony setup-agent` to deploy it (or run a DevEco " +
                "UI test once). See docs/harmonyos.md. Last error: ${lastError?.message}"
        )
    }

    /**
     * Send a `Driver.create` probe on [conn] and return the handle string.
     * Used inside [ensureStarted]'s readiness poll. Throws on any I/O error.
     */
    private fun probeCreate(conn: DaemonConnection): String {
        val requestId = System.currentTimeMillis().toString()
        val root = mapper.createObjectNode().apply {
            put("module", "com.ohos.devicetest.hypiumApiHelper")
            put("method", "callHypiumApi")
            putObject("params").apply {
                put("api", "Driver.create")
                putNull("this")
                putArray("args")
                put("message_type", "hypium")
            }
            put("request_id", requestId)
        }
        conn.sendLine(mapper.writeValueAsString(root))
        val line = conn.readMessage()
        val node = mapper.readTree(line)
        if (node.has("exception")) {
            throw IOException("daemon exception: ${node.path("exception").asText()}")
        }
        val handle = node.path("result").asText()
        if (handle.isBlank()) throw IOException("blank handle in probe response: $line")
        return handle
    }

    /**
     * Perform the `Driver.create` handshake and cache the driver handle.
     * If [ensureStarted] already performed the probe create (which it does),
     * this is a no-op (returns the cached handle).  Can be called explicitly
     * after [ensureStarted] for compatibility.
     *
     * @return The driver handle string (e.g. `"Driver#0"`).
     */
    fun create(): String {
        // If ensureStarted already set the handle via probe, just return it.
        val existing = driverHandle
        if (existing != null) {
            LOGGER.debug("UiTestDaemonClient: create() returning cached handle='$existing'")
            return existing
        }

        val resp = sendRequest(
            api = "Driver.create",
            thisHandle = null,
            args = emptyList<Any>(),
        )
        val handle = resp.path("result").asText()
        if (handle.isBlank()) {
            throw IOException("UiTestDaemonClient: Driver.create returned blank handle: $resp")
        }
        driverHandle = handle
        LOGGER.debug("UiTestDaemonClient: Driver.create → handle='$handle'")
        return handle
    }

    /**
     * Call a uitest daemon API method using the current driver handle.
     *
     * @throws IllegalStateException if [create] has not been called yet.
     * @throws IOException           if the response contains an `exception` field.
     */
    fun callApi(api: String, args: List<Any>): JsonNode {
        val handle = driverHandle
            ?: throw IllegalStateException("UiTestDaemonClient: callApi('$api') called before create()")
        return sendRequest(api = api, thisHandle = handle, args = args)
    }

    /** Convenience: `Driver.setDisplayRotationEnabled`. */
    fun setDisplayRotationEnabled(enabled: Boolean) {
        callApi("Driver.setDisplayRotationEnabled", listOf(enabled))
    }

    /** Convenience: `Driver.setDisplayRotation` — arg is 0..3 (ROTATION_0 … ROTATION_270). */
    fun setDisplayRotation(rotation: Int) {
        callApi("Driver.setDisplayRotation", listOf(rotation))
    }

    /**
     * Convenience: `Driver.getDisplaySize`.
     * @return Pair(width, height) in pixels.
     */
    fun getDisplaySize(): Pair<Int, Int> {
        val result = callApi("Driver.getDisplaySize", emptyList())
        val x = result.path("result").path("x").asInt()
        val y = result.path("result").path("y").asInt()
        return x to y
    }

    /**
     * Close the daemon connection and remove the port forward.
     * Best-effort: cleanup errors are logged but not re-thrown.
     */
    fun close() {
        runCatching { connection?.close() }.onFailure {
            LOGGER.warn("UiTestDaemonClient: error closing connection: ${it.message}")
        }
        connection = null
        driverHandle = null

        runCatching { hdc.killForward(port, port) }.onFailure {
            LOGGER.warn("UiTestDaemonClient: error removing fport $port: ${it.message}")
        }
    }

    // -----------------------------------------------------------------------
    // Internal helpers
    // -----------------------------------------------------------------------

    /**
     * Build, send, and receive one `callHypiumApi` request/response pair.
     * The envelope exactly matches the verbatim transcript in the facts doc.
     */
    private fun sendRequest(
        api: String,
        thisHandle: String?,
        args: List<Any>,
    ): JsonNode {
        val conn = connection
            ?: throw IllegalStateException(
                "UiTestDaemonClient: not connected — call ensureStarted() first"
            )

        val requestId = System.currentTimeMillis().toString()

        // Build the envelope using Jackson node API so we get compact JSON with no
        // extra whitespace (important: the daemon expects compact, not pretty-printed).
        val root = mapper.createObjectNode().apply {
            put("module", "com.ohos.devicetest.hypiumApiHelper")
            put("method", "callHypiumApi")
            putObject("params").apply {
                put("api", api)
                if (thisHandle != null) put("this", thisHandle) else putNull("this")
                putArray("args").also { arr ->
                    args.forEach { value ->
                        when (value) {
                            is Boolean -> arr.add(value)
                            is Int -> arr.add(value)
                            is Long -> arr.add(value)
                            is Double -> arr.add(value)
                            is Float -> arr.add(value.toDouble())
                            is String -> arr.add(value)
                            else -> arr.add(value.toString())
                        }
                    }
                }
                put("message_type", "hypium")
            }
            put("request_id", requestId)
        }

        val json = mapper.writeValueAsString(root)
        LOGGER.debug("UiTestDaemonClient REQ: $json")
        conn.sendLine(json)

        val responseLine = conn.readMessage()
        LOGGER.debug("UiTestDaemonClient RESP: $responseLine")

        val responseNode = mapper.readTree(responseLine)

        // surface daemon-side exceptions immediately
        if (responseNode.has("exception")) {
            throw IOException(
                "UiTestDaemonClient: daemon exception for '$api': ${responseNode.path("exception").asText()}"
            )
        }

        return responseNode
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(UiTestDaemonClient::class.java)
        private const val POLL_INTERVAL_MS = 200L
        /** Short read timeout for startup probes — allows rapid retries within startupTimeoutMs. */
        private const val PROBE_READ_TIMEOUT_MS = 2_000L
        /** Normal read timeout for the live session after startup is confirmed. */
        private const val SESSION_READ_TIMEOUT_MS = 30_000L
    }
}
