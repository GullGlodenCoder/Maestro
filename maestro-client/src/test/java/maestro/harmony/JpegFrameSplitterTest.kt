package maestro.harmony

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class JpegFrameSplitterTest {

    private val soi = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    private val eoi = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    private fun frame(payload: String) = soi + payload.toByteArray() + eoi

    @Test
    fun `single complete frame in one chunk`() {
        val splitter = JpegFrameSplitter()
        val frames = splitter.feed(frame("AAA"))
        assertThat(frames).hasSize(1)
        assertThat(frames[0]).isEqualTo(frame("AAA"))
    }

    @Test
    fun `two frames in one chunk`() {
        val splitter = JpegFrameSplitter()
        val frames = splitter.feed(frame("A") + frame("B"))
        assertThat(frames).hasSize(2)
        assertThat(frames[0]).isEqualTo(frame("A"))
        assertThat(frames[1]).isEqualTo(frame("B"))
    }

    @Test
    fun `frame split across chunks emits after second feed`() {
        val splitter = JpegFrameSplitter()
        val whole = frame("ABCDEF")
        assertThat(splitter.feed(whole.copyOfRange(0, 4))).isEmpty()
        val frames = splitter.feed(whole.copyOfRange(4, whole.size))
        assertThat(frames).hasSize(1)
        assertThat(frames[0]).isEqualTo(whole)
    }

    @Test
    fun `marker itself split across chunks`() {
        val splitter = JpegFrameSplitter()
        val whole = frame("XY")
        // split in the middle of the trailing FF D9 marker
        assertThat(splitter.feed(whole.copyOfRange(0, whole.size - 1))).isEmpty()
        val frames = splitter.feed(whole.copyOfRange(whole.size - 1, whole.size))
        assertThat(frames).hasSize(1)
        assertThat(frames[0]).isEqualTo(whole)
    }

    @Test
    fun `garbage before SOI is discarded`() {
        val splitter = JpegFrameSplitter()
        val frames = splitter.feed("garbage".toByteArray() + frame("A"))
        assertThat(frames).hasSize(1)
        assertThat(frames[0]).isEqualTo(frame("A"))
    }
}
