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
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.slf4j.LoggerFactory
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Socket

// -----------------------------------------------------------------------
// Connection seam — keep I/O in one place so unit tests can inject a fake
// -----------------------------------------------------------------------

/** A single bidirectional channel to the uitest daemon. */
interface DaemonConnection {
    fun sendLine(json: String)
    fun readLine(): String
    fun close()
}

/** Factory that opens a [DaemonConnection] to [host]:[port]. */
fun interface DaemonConnectionFactory {
    fun connect(host: String, port: Int): DaemonConnection
}

/** Production TCP socket implementation. */
private class TcpDaemonConnection(private val socket: Socket) : DaemonConnection {
    private val writer = PrintWriter(socket.getOutputStream(), true)
    private val reader = BufferedReader(InputStreamReader(socket.getInputStream()))

    override fun sendLine(json: String) {
        writer.println(json)
    }

    override fun readLine(): String = reader.readLine()
        ?: throw IOException("uitest daemon closed the connection unexpectedly")

    override fun close() {
        runCatching { socket.close() }
    }
}

// -----------------------------------------------------------------------
// Main client
// -----------------------------------------------------------------------

/**
 * Kotlin client for the HarmonyOS uitest daemon that listens on TCP port [port].
 *
 * The daemon speaks a newline-delimited JSON protocol (`callHypiumApi` envelope)
 * documented in `docs/superpowers/plans/harmony-daemon-facts.md`.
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
    private val connFactory: DaemonConnectionFactory = DaemonConnectionFactory { host, p ->
        val socket = Socket(host, p).also { it.soTimeout = 10_000 }
        TcpDaemonConnection(socket)
    },
    /** Maximum time in ms to wait for the daemon to start accepting connections. */
    private val startupTimeoutMs: Long = 5_000L,
) {
    private val mapper = jacksonObjectMapper()
    private var connection: DaemonConnection? = null
    private var driverHandle: String? = null

    // -----------------------------------------------------------------------
    // Lifecycle
    // -----------------------------------------------------------------------

    /**
     * Start the uitest daemon on the device (if not already running) and set up
     * the port forward, then poll until the daemon accepts connections.
     *
     * The call is idempotent: if the daemon is already up and the port forward
     * already exists, the shell/forward calls are harmless no-ops.
     *
     * @throws IllegalStateException if the daemon does not respond within ~5 s.
     */
    fun ensureStarted() {
        LOGGER.info("UiTestDaemonClient: starting daemon on device '${hdc.serial}' port $port")

        // 1. Start the daemon in the background (best-effort; no-op if already running).
        //    We run it via `hdc shell` with nohup-style backgrounding so the hdc process
        //    does not block waiting for the daemon to exit.
        try {
            hdc.shell("uitest start-daemon singleness > /dev/null 2>&1 &")
        } catch (_: IOException) {
            // The shell command itself may fail immediately if the daemon is already
            // running; ignore and proceed to fport + poll.
        }

        // 2. Forward the port (idempotent on HarmonyOS — repeated fport is a no-op).
        try {
            hdc.forward(port, port)
        } catch (e: IOException) {
            LOGGER.warn("UiTestDaemonClient: fport ${port} failed (may already exist): ${e.message}")
        }

        // 3. Poll-connect up to startupTimeoutMs.
        val deadlineMs = System.currentTimeMillis() + startupTimeoutMs
        var lastError: Exception? = null
        while (System.currentTimeMillis() < deadlineMs) {
            try {
                val conn = connFactory.connect("127.0.0.1", port)
                connection = conn
                LOGGER.info("UiTestDaemonClient: connected to daemon on port $port")
                return
            } catch (e: Exception) {
                lastError = e
                Thread.sleep(POLL_INTERVAL_MS)
            }
        }

        throw IllegalStateException(
            "HarmonyOS uitest daemon did not start on port $port — the device needs the uitest " +
                "agent deployed (DevEco pushes it automatically; or deploy via hmdriver2). " +
                "See docs/harmonyos.md. Last error: ${lastError?.message}"
        )
    }

    /**
     * Perform the mandatory `Driver.create` handshake.  Returns (and caches) the
     * driver handle (`"Driver#0"`).  Must be called after [ensureStarted].
     */
    fun create(): String {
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

        val responseLine = conn.readLine()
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
    }
}
