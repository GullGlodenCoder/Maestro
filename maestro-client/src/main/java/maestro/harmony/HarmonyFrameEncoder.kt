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

import org.jcodec.api.awt.AWTSequenceEncoder
import org.slf4j.LoggerFactory
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO

/**
 * Encodes successive JPEG frames into a video file. Seam so the recording pipeline
 * can be unit-tested without real encoding.
 */
interface FrameEncoder {
    fun encode(jpegFrame: ByteArray)

    /** Finalize and return the video file. Idempotent. Caller owns (and deletes) the file. */
    fun finish(): File
}

/**
 * jcodec-based H.264/mp4 encoder. Frames are encoded incrementally as they arrive
 * (constant memory). H.264 requires even dimensions — odd frames are cropped by 1px.
 *
 * jcodec 0.2.5: SinkImpl.finish() is safe with zero frames — it logs a warning and
 * closes the stream without throwing, so no frameCount guard is needed.
 *
 * Not thread-safe: [encode] and [finish] must not run concurrently. Callers must
 * establish a happens-before edge (e.g. `Thread.join()`) between the last [encode]
 * and [finish].
 */
class JcodecFrameEncoder(fps: Int = 10) : FrameEncoder {

    private val outputFile: File = File.createTempFile("maestro-harmony-recording", ".mp4")
        // Safety net for the construct-then-abandon path (e.g. the capture connection dies
        // before close() reaches finish()): the caller's delete() still applies on success.
        .apply { deleteOnExit() }
    private val encoder: AWTSequenceEncoder = AWTSequenceEncoder.createSequenceEncoder(outputFile, fps)
    private var finished = false
    private var frameCount = 0

    override fun encode(jpegFrame: ByteArray) {
        check(!finished) { "encode() after finish()" }
        val image = runCatching { ImageIO.read(ByteArrayInputStream(jpegFrame)) }.getOrNull()
        if (image == null) {
            LOGGER.warn("JcodecFrameEncoder: skipping undecodable frame (${jpegFrame.size} bytes)")
            return
        }
        encoder.encodeImage(evenSized(image))
        frameCount++
    }

    override fun finish(): File {
        if (!finished) {
            encoder.finish()
            finished = true
            LOGGER.info("JcodecFrameEncoder: finished $frameCount frames → $outputFile")
        }
        return outputFile
    }

    private fun evenSized(image: BufferedImage): BufferedImage {
        val w = image.width and 1.inv()
        val h = image.height and 1.inv()
        if (w == image.width && h == image.height) return image
        val cropped = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = cropped.createGraphics()
        g.drawImage(image, 0, 0, w, h, 0, 0, w, h, null)
        g.dispose()
        return cropped
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(JcodecFrameEncoder::class.java)
    }
}
