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

import maestro.ScreenRecording
import okio.Sink
import okio.buffer
import okio.source
import org.slf4j.LoggerFactory
import java.io.IOException
import java.net.Socket

/**
 * Raw bidirectional channel for the daemon's capture stream. Unlike [DaemonConnection]
 * this is NOT line-oriented: the ack and the JPEG stream are raw bytes.
 */
interface CaptureConnection {
    fun sendLine(json: String)

    /** Read up to `buffer.size` raw bytes; returns the count read, or -1 on EOF. */
    fun read(buffer: ByteArray): Int
    fun close()
}

/** Factory that opens a [CaptureConnection] to [host]:[port]. */
fun interface CaptureConnectionFactory {
    fun connect(host: String, port: Int): CaptureConnection
}

/** Production TCP socket implementation. */
internal class TcpCaptureConnection(private val socket: Socket) : CaptureConnection {
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()

    override fun sendLine(json: String) {
        output.write((json + "\n").toByteArray(Charsets.UTF_8))
        output.flush()
    }

    override fun read(buffer: ByteArray): Int = input.read(buffer)

    override fun close() {
        runCatching { socket.close() }
    }
}

/**
 * A live HarmonyOS screen recording over the uitest daemon capture stream.
 *
 * Protocol (mirrors hmdriver2 `RecordClient`): send `Captures.startCaptureScreen`, read one
 * raw ack chunk (must contain `"true"` — daemon responses are NOT newline-terminated), then
 * consume the raw JPEG stream on a background thread, feeding frames to [encoder]. [close]
 * sends `stopCaptureScreen`, joins the reader (the happens-before edge [JcodecFrameEncoder]
 * requires), finalizes the encoder, and copies the mp4 into [out].
 *
 * Threading contract: [FrameEncoder.encode] is called only from the reader thread;
 * [FrameEncoder.finish] is called only after [Thread.join] in [close] — that is the
 * no-concurrent-access guarantee [JcodecFrameEncoder] requires.
 *
 * The caller must call [start] (exactly once) before use; the daemon must already be
 * running (see `HarmonyDriver.startScreenRecording`, which calls `ensureDaemon()` first).
 */
class HarmonyScreenRecording(
    private val connFactory: CaptureConnectionFactory = CaptureConnectionFactory { host, port ->
        TcpCaptureConnection(Socket(host, port).also { it.soTimeout = READ_TIMEOUT_MS })
    },
    private val encoder: FrameEncoder = JcodecFrameEncoder(fps = FPS),
    private val out: Sink,
    private val port: Int = 8012,
) : ScreenRecording {

    private var connection: CaptureConnection? = null
    private var readerThread: Thread? = null

    @Volatile
    private var stopped = false

    private var started = false

    /**
     * Open the capture socket, verify the daemon ack, and start the background JPEG reader.
     *
     * @throws IOException if the daemon rejects `startCaptureScreen`.
     */
    fun start() {
        check(connection == null && !started) { "start() may only be called once" }
        val conn = connFactory.connect("127.0.0.1", port)
        connection = conn
        conn.sendLine(captureEnvelope("startCaptureScreen"))

        // Single raw read, mirroring hmdriver2: any JPEG bytes the TCP stack coalesces into
        // this ack read are intentionally dropped — the splitter resyncs on the next SOI,
        // so at most the first partial frame is lost.
        val ackBuffer = ByteArray(1024)
        val n = conn.read(ackBuffer)
        val ack = if (n > 0) String(ackBuffer, 0, n) else ""
        if (!ack.contains("true")) {
            connection = null
            conn.close()
            throw IOException("HarmonyOS daemon refused startCaptureScreen: $ack")
        }

        val splitter = JpegFrameSplitter()
        readerThread = Thread {
            val buffer = ByteArray(READ_BUFFER_SIZE)
            try {
                while (!stopped) {
                    val count = conn.read(buffer)
                    if (count == -1) break
                    if (count == 0) continue
                    splitter.feed(buffer.copyOf(count)).forEach { jpegFrame ->
                        // Per-frame isolation: one corrupt frame must not abort the recording.
                        try {
                            encoder.encode(jpegFrame)
                        } catch (e: Exception) {
                            LOGGER.warn("HarmonyScreenRecording: dropping frame (${e.message})")
                        }
                    }
                }
            } catch (e: Exception) {
                if (!stopped) LOGGER.warn("HarmonyScreenRecording: stream read failed: ${e.message}")
            }
        }.apply {
            name = "maestro-harmony-screenrecording"
            isDaemon = true
            start()
        }
        started = true
        LOGGER.info("HarmonyScreenRecording: started (port $port)")
    }

    /**
     * Stop the capture: signal the reader, send `stopCaptureScreen`, join the reader thread
     * (establishes the happens-before edge encode→finish), finalize the encoder, and copy
     * the mp4 to [out]. Deletes the temp file in a `finally` block regardless of outcome.
     */
    override fun close() {
        if (!started) return
        stopped = true
        val conn = connection ?: return
        runCatching { conn.sendLine(captureEnvelope("stopCaptureScreen")) }
        runCatching { readerThread?.join(JOIN_TIMEOUT_MS) }
        if (readerThread?.isAlive == true) {
            LOGGER.warn("HarmonyScreenRecording: reader thread still alive after ${JOIN_TIMEOUT_MS}ms join — output may be incomplete")
        }
        runCatching { conn.close() }
        connection = null

        val mp4 = encoder.finish()
        try {
            mp4.source().use { source -> out.buffer().use { it.writeAll(source) } }
        } finally {
            mp4.delete()
        }
        LOGGER.info("HarmonyScreenRecording: closed, video written")
    }

    private fun captureEnvelope(api: String): String =
        """{"module":"com.ohos.devicetest.hypiumApiHelper","method":"Captures","params":{"api":"$api","args":[]},"request_id":"${System.currentTimeMillis()}"}"""

    companion object {
        private val LOGGER = LoggerFactory.getLogger(HarmonyScreenRecording::class.java)
        private const val FPS = 10
        private const val READ_BUFFER_SIZE = 256 * 1024
        private const val READ_TIMEOUT_MS = 30_000
        private const val JOIN_TIMEOUT_MS = 5_000L
    }
}
