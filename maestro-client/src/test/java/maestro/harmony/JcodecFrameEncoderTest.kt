package maestro.harmony

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class JcodecFrameEncoderTest {

    private fun syntheticJpeg(w: Int, h: Int, rgb: Int): ByteArray {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until w) for (y in 0 until h) img.setRGB(x, y, rgb)
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "jpg", out)
        return out.toByteArray()
    }

    @Test
    fun `encodes jpeg frames into an mp4 file`() {
        val encoder = JcodecFrameEncoder(fps = 10)
        repeat(3) { encoder.encode(syntheticJpeg(64, 48, 0xFF0000 shr (it * 8))) }
        val mp4 = encoder.finish()
        try {
            val bytes = mp4.readBytes()
            assertThat(bytes.size).isGreaterThan(100)
            assertThat(String(bytes, 4, 4, Charsets.US_ASCII)).isEqualTo("ftyp")
        } finally {
            mp4.delete()
        }
    }

    @Test
    fun `odd dimensions are cropped to even`() {
        val encoder = JcodecFrameEncoder(fps = 10)
        encoder.encode(syntheticJpeg(63, 47, 0x00FF00))  // odd × odd must not throw
        val mp4 = encoder.finish()
        try {
            assertThat(mp4.length()).isGreaterThan(0)
        } finally {
            mp4.delete()
        }
    }

    @Test
    fun `undecodable frame is skipped not fatal`() {
        val encoder = JcodecFrameEncoder(fps = 10)
        encoder.encode(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3))  // not a real JPEG
        encoder.encode(syntheticJpeg(64, 48, 0x0000FF))
        val mp4 = encoder.finish()
        try {
            assertThat(mp4.length()).isGreaterThan(0)
        } finally {
            mp4.delete()
        }
    }
}
