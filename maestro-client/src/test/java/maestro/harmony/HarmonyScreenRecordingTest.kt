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

import com.google.common.truth.Truth.assertThat
import okio.Buffer
import org.junit.jupiter.api.Test
import java.io.File

class HarmonyScreenRecordingTest {

    private val soi = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    private val eoi = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    private fun frame(payload: String) = soi + payload.toByteArray() + eoi

    /** Scripted connection: ack, then JPEG chunks, then EOF. Records everything sent. */
    private class FakeCaptureConnection(
        ack: String,
        frames: List<ByteArray>,
    ) : CaptureConnection {
        val sentLines = mutableListOf<String>()
        private val reads = ArrayDeque<ByteArray>().apply {
            add(ack.toByteArray())
            frames.forEach { add(it) }
        }
        var closed = false

        override fun sendLine(json: String) { sentLines.add(json) }
        override fun read(buffer: ByteArray): Int {
            val next = reads.removeFirstOrNull() ?: return -1
            next.copyInto(buffer)
            return next.size
        }
        override fun close() { closed = true }
    }

    private class FakeEncoder : FrameEncoder {
        val frames = mutableListOf<ByteArray>()
        val output: File = File.createTempFile("fake", ".mp4").apply { writeText("FAKEMP4") }
        override fun encode(jpegFrame: ByteArray) { frames.add(jpegFrame) }
        override fun finish(): File = output
    }

    @Test
    fun `records frames and writes encoder output to sink on close`() {
        val conn = FakeCaptureConnection("""{"result":true}""", listOf(frame("A"), frame("B")))
        val encoder = FakeEncoder()
        val sink = Buffer()

        val recording = HarmonyScreenRecording(
            connFactory = { _, _ -> conn },
            encoder = encoder,
            out = sink,
        )
        recording.start()
        // Wait for reader thread to consume both frames (up to 2 s)
        val deadline = System.currentTimeMillis() + 2_000
        while (encoder.frames.size < 2 && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        recording.use { }  // close()

        // start envelope
        assertThat(conn.sentLines.first()).contains(""""method":"Captures"""")
        assertThat(conn.sentLines.first()).contains("startCaptureScreen")
        // stop envelope sent on close
        assertThat(conn.sentLines.last()).contains("stopCaptureScreen")
        // both frames reached the encoder
        assertThat(encoder.frames).hasSize(2)
        // encoder output landed in the sink
        assertThat(sink.readUtf8()).isEqualTo("FAKEMP4")
        assertThat(conn.closed).isTrue()
    }

    @Test
    fun `start throws when daemon ack is not true`() {
        val conn = FakeCaptureConnection("""{"exception":"capture busy"}""", emptyList())
        val recording = HarmonyScreenRecording(
            connFactory = { _, _ -> conn },
            encoder = FakeEncoder(),
            out = Buffer(),
        )
        org.junit.jupiter.api.assertThrows<java.io.IOException> { recording.start() }
    }

    @Test
    fun `one bad frame does not stop the recording`() {
        // Encoder that throws on the first frame only
        class FlakyEncoder : FrameEncoder {
            val frames = mutableListOf<ByteArray>()
            val output: File = File.createTempFile("flaky", ".mp4").apply { writeText("OK") }
            var first = true
            override fun encode(jpegFrame: ByteArray) {
                if (first) { first = false; throw RuntimeException("boom") }
                frames.add(jpegFrame)
            }
            override fun finish(): File = output
        }
        val conn = FakeCaptureConnection("""{"result":true}""", listOf(frame("A"), frame("B")))
        val encoder = FlakyEncoder()
        val sink = Buffer()
        val recording = HarmonyScreenRecording(connFactory = { _, _ -> conn }, encoder = encoder, out = sink)
        recording.start()
        // Wait for reader thread to process both frames (up to 2 s)
        val deadline = System.currentTimeMillis() + 2_000
        while (encoder.frames.size < 1 && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        recording.use { }
        // first frame lost to the exception, second still encoded
        assertThat(encoder.frames).hasSize(1)
        assertThat(sink.readUtf8()).isEqualTo("OK")
    }

    @Test
    fun `temp file is deleted after close`() {
        val conn = FakeCaptureConnection("""{"result":true}""", listOf(frame("A")))
        val encoder = FakeEncoder()
        val recording = HarmonyScreenRecording(connFactory = { _, _ -> conn }, encoder = encoder, out = Buffer())
        recording.start()
        // Wait for reader thread to process the frame (up to 2 s)
        val deadline = System.currentTimeMillis() + 2_000
        while (encoder.frames.size < 1 && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        recording.use { }
        assertThat(encoder.output.exists()).isFalse()
    }

    @Test
    fun `close after failed start does not write the sink`() {
        val conn = FakeCaptureConnection("""{"exception":"capture busy"}""", emptyList())
        val sink = Buffer()
        val recording = HarmonyScreenRecording(connFactory = { _, _ -> conn }, encoder = FakeEncoder(), out = sink)
        runCatching { recording.start() }
        recording.close()   // must be a no-op
        assertThat(sink.size).isEqualTo(0)
    }

    @Test
    fun `frame split across two reads is still encoded`() {
        val whole = frame("SPLITME")
        val conn = FakeCaptureConnection(
            """{"result":true}""",
            listOf(whole.copyOfRange(0, 5), whole.copyOfRange(5, whole.size)),
        )
        val encoder = FakeEncoder()
        val recording = HarmonyScreenRecording(connFactory = { _, _ -> conn }, encoder = encoder, out = Buffer())
        recording.start()
        // poll for the frame before closing (reader thread is async)
        val deadline = System.currentTimeMillis() + 2_000
        while (encoder.frames.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        recording.use { }
        assertThat(encoder.frames).hasSize(1)
        assertThat(encoder.frames[0]).isEqualTo(whole)
    }
}
