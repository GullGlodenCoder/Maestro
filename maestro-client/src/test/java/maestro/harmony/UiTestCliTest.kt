package maestro.harmony

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

class UiTestCliTest {

    private lateinit var hdc: HdcClient
    private lateinit var cli: UiTestCli

    @BeforeEach
    fun setUp() {
        hdc = mockk(relaxed = true)
        cli = UiTestCli(hdc)
    }

    // -------------------------------------------------------------------------
    // dumpLayout
    // -------------------------------------------------------------------------

    @Test
    fun `dumpLayout calls shell with uitest dumpLayout command`() {
        // fileRecv writes nothing; readText returns "" for an empty temp file, that's fine
        every { hdc.fileRecv(any(), any()) } answers {
            // write a small JSON so readText succeeds
            val localFile = arg<File>(1)
            localFile.writeText("{}")
        }

        cli.dumpLayout()

        verify { hdc.shell("uitest dumpLayout -p /data/local/tmp/maestro_dump.json") }
    }

    @Test
    fun `dumpLayout calls fileRecv with dump remote path`() {
        every { hdc.fileRecv(any(), any()) } answers {
            val localFile = arg<File>(1)
            localFile.writeText("{}")
        }

        cli.dumpLayout()

        val remoteSlot = slot<String>()
        verify { hdc.fileRecv(capture(remoteSlot), any()) }
        assertThat(remoteSlot.captured).isEqualTo("/data/local/tmp/maestro_dump.json")
    }

    // -------------------------------------------------------------------------
    // screenCap
    // -------------------------------------------------------------------------

    @Test
    fun `screenCap calls shell with screenCap command`() {
        every { hdc.fileRecv(any(), any()) } answers {
            val localFile = arg<File>(1)
            localFile.writeBytes(ByteArray(4))
        }

        cli.screenCap()

        verify { hdc.shell("uitest screenCap -p /data/local/tmp/maestro_screen.png") }
    }

    @Test
    fun `screenCap calls fileRecv with screenshot remote path`() {
        every { hdc.fileRecv(any(), any()) } answers {
            val localFile = arg<File>(1)
            localFile.writeBytes(ByteArray(4))
        }

        cli.screenCap()

        val remoteSlot = slot<String>()
        verify { hdc.fileRecv(capture(remoteSlot), any()) }
        assertThat(remoteSlot.captured).isEqualTo("/data/local/tmp/maestro_screen.png")
    }

    // -------------------------------------------------------------------------
    // uiInputClick
    // -------------------------------------------------------------------------

    @Test
    fun `uiInputClick calls shell with click x y`() {
        cli.uiInputClick(100, 200)
        verify { hdc.shell("uitest uiInput click 100 200") }
    }

    // -------------------------------------------------------------------------
    // uiInputLongClick
    // -------------------------------------------------------------------------

    @Test
    fun `uiInputLongClick calls shell with longClick x y`() {
        cli.uiInputLongClick(50, 75)
        verify { hdc.shell("uitest uiInput longClick 50 75") }
    }

    // -------------------------------------------------------------------------
    // uiInputDoubleClick
    // -------------------------------------------------------------------------

    @Test
    fun `uiInputDoubleClick calls shell with doubleClick x y`() {
        cli.uiInputDoubleClick(30, 40)
        verify { hdc.shell("uitest uiInput doubleClick 30 40") }
    }

    // -------------------------------------------------------------------------
    // uiInputSwipe
    // -------------------------------------------------------------------------

    @Test
    fun `uiInputSwipe calls shell with swipe x1 y1 x2 y2 velocity`() {
        cli.uiInputSwipe(10, 20, 300, 400, 1200)
        verify { hdc.shell("uitest uiInput swipe 10 20 300 400 1200") }
    }

    @Test
    fun `uiInputSwipe uses default velocity 600 when not specified`() {
        cli.uiInputSwipe(0, 0, 100, 100)
        verify { hdc.shell("uitest uiInput swipe 0 0 100 100 600") }
    }

    // -------------------------------------------------------------------------
    // uiInputText
    // -------------------------------------------------------------------------

    @Test
    fun `uiInputText calls shell with inputText x y text`() {
        cli.uiInputText(5, 10, "hello")
        verify { hdc.shell("uitest uiInput inputText 5 10 hello") }
    }

    /**
     * Baseline test documenting CURRENT (pre-P5) behaviour for multi-word input:
     * spaces in [text] are passed through raw, so the shell command contains an unquoted
     * space. P5 will add escaping and update this test.
     */
    @Test
    fun `uiInputText baseline - multi-word text is interpolated raw (P5 will fix escaping)`() {
        cli.uiInputText(5, 10, "hello world")
        verify { hdc.shell("uitest uiInput inputText 5 10 hello world") }
    }

    // -------------------------------------------------------------------------
    // uiInputTextFocused
    // -------------------------------------------------------------------------

    @Test
    fun `uiInputTextFocused calls shell with text command`() {
        cli.uiInputTextFocused("world")
        verify { hdc.shell("uitest uiInput text world") }
    }

    /**
     * Baseline test documenting CURRENT (pre-P5) behaviour for multi-word input:
     * spaces in [text] are passed through raw, so the shell command contains an unquoted
     * space. P5 will add escaping and update this test.
     */
    @Test
    fun `uiInputTextFocused baseline - multi-word text is interpolated raw (P5 will fix escaping)`() {
        cli.uiInputTextFocused("hello world")
        verify { hdc.shell("uitest uiInput text hello world") }
    }

    // -------------------------------------------------------------------------
    // uiInputKey
    // -------------------------------------------------------------------------

    @Test
    fun `uiInputKey calls shell with keyEvent command`() {
        cli.uiInputKey("Back")
        verify { hdc.shell("uitest uiInput keyEvent Back") }
    }

    @Test
    fun `uiInputKey calls shell with Home keyEvent`() {
        cli.uiInputKey("Home")
        verify { hdc.shell("uitest uiInput keyEvent Home") }
    }
}
