package maestro.drivers

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifySequence
import maestro.DeviceInfo
import maestro.KeyCode
import maestro.Point
import maestro.SwipeDirection
import maestro.device.Device
import maestro.device.Platform
import maestro.harmony.HdcClient
import maestro.harmony.ProcessResult
import maestro.harmony.UiTestCli
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * L2 (command-contract) tests for HarmonyDriver P5 input methods.
 * Uses MockK to assert exact UiTestCli calls without a real device.
 *
 * Tasks 5.3, 5.4, 5.5
 */
class HarmonyDriverInputTest {

    private val SERIAL = "TEST_INPUT_001"
    private val DEVICE_WIDTH = 1320
    private val DEVICE_HEIGHT = 2120

    private lateinit var uiTest: UiTestCli
    private lateinit var driver: HarmonyDriver

    @BeforeEach
    fun setUp() {
        val hdc = HdcClient(SERIAL) { ProcessResult(0, "", "") }
        uiTest = mockk(relaxed = true)

        // stub dumpLayout to return fixture JSON with root bounds [0,0][1320,2120]
        val fixtureJson = """
            {
              "attributes": {
                "bounds": "[0,0][$DEVICE_WIDTH,$DEVICE_HEIGHT]",
                "text": "", "type": "", "id": "", "key": "", "description": "",
                "clickable": "", "enabled": "", "focused": "", "checked": "",
                "selected": "", "scrollable": ""
              },
              "children": []
            }
        """.trimIndent()
        every { uiTest.dumpLayout() } returns fixtureJson
        every { uiTest.screenCap() } returns byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

        driver = HarmonyDriver(
            hdc = hdc,
            uiTest = uiTest,
            listTargetsFn = { listOf(SERIAL to Device.DeviceType.REAL) },
        )
        driver.open()
    }

    // =========================================================================
    // Task 5.3 — tap, longPress, backPress, pressKey
    // =========================================================================

    @Test
    fun `tap calls uiInputClick with exact x and y`() {
        driver.tap(Point(123, 456))
        verify(exactly = 1) { uiTest.uiInputClick(123, 456) }
    }

    @Test
    fun `tap with origin coordinates`() {
        driver.tap(Point(0, 0))
        verify(exactly = 1) { uiTest.uiInputClick(0, 0) }
    }

    @Test
    fun `longPress calls uiInputLongClick with exact x and y`() {
        driver.longPress(Point(300, 700))
        verify(exactly = 1) { uiTest.uiInputLongClick(300, 700) }
    }

    @Test
    fun `backPress calls uiInputKey with Back`() {
        driver.backPress()
        verify(exactly = 1) { uiTest.uiInputKey("Back") }
    }

    @Test
    fun `pressKey HOME calls uiInputKey with Home`() {
        driver.pressKey(KeyCode.HOME)
        verify(exactly = 1) { uiTest.uiInputKey("Home") }
    }

    @Test
    fun `pressKey BACK calls uiInputKey with Back`() {
        driver.pressKey(KeyCode.BACK)
        verify(exactly = 1) { uiTest.uiInputKey("Back") }
    }

    @Test
    fun `pressKey ENTER calls uiInputKey with 2054`() {
        driver.pressKey(KeyCode.ENTER)
        verify(exactly = 1) { uiTest.uiInputKey("2054") }
    }

    @Test
    fun `pressKey BACKSPACE calls uiInputKey with 2055`() {
        driver.pressKey(KeyCode.BACKSPACE)
        verify(exactly = 1) { uiTest.uiInputKey("2055") }
    }

    @Test
    fun `pressKey VOLUME_UP calls uiInputKey with 16`() {
        driver.pressKey(KeyCode.VOLUME_UP)
        verify(exactly = 1) { uiTest.uiInputKey("16") }
    }

    // =========================================================================
    // Task 5.4 — swipe(start, end, durationMs)
    // =========================================================================

    @Test
    fun `swipe start end calls uiInputSwipe with velocity derived from distance and duration`() {
        // distance = 1000px horizontal, duration = 500ms → velocity = 2000 px/s
        val start = Point(100, 500)
        val end = Point(1100, 500)
        driver.swipe(start, end, 500)
        verify(exactly = 1) { uiTest.uiInputSwipe(100, 500, 1100, 500, 2000) }
    }

    @Test
    fun `swipe tiny duration clamps velocity to 40000`() {
        val start = Point(0, 500)
        val end = Point(1000, 500)
        driver.swipe(start, end, 1)  // 1ms → huge velocity → clamp to 40000
        verify(exactly = 1) { uiTest.uiInputSwipe(0, 500, 1000, 500, 40000) }
    }

    @Test
    fun `swipe large duration clamps velocity to 200`() {
        val start = Point(0, 0)
        val end = Point(10, 0)
        driver.swipe(start, end, 100_000)  // 100s, 10px → 0.1 px/s → clamp to 200
        verify(exactly = 1) { uiTest.uiInputSwipe(0, 0, 10, 0, 200) }
    }

    // =========================================================================
    // Task 5.4 — swipe(direction, durationMs) — ratio-based coords
    // =========================================================================

    @Test
    fun `swipe UP uses correct ratio coordinates`() {
        // UP: start=(0.5w, 0.5h) → end=(0.5w, 0.1h)
        val expectedStartX = (DEVICE_WIDTH * 0.5f).toInt()   // 660
        val expectedStartY = (DEVICE_HEIGHT * 0.5f).toInt()  // 1060
        val expectedEndX = (DEVICE_WIDTH * 0.5f).toInt()     // 660
        val expectedEndY = (DEVICE_HEIGHT * 0.1f).toInt()    // 212

        driver.swipe(SwipeDirection.UP, 500)

        verify(exactly = 1) {
            uiTest.uiInputSwipe(
                expectedStartX, expectedStartY,
                expectedEndX, expectedEndY,
                any()
            )
        }
    }

    @Test
    fun `swipe DOWN uses correct ratio coordinates`() {
        // DOWN: start=(0.5w,0.2h) → end=(0.5w,0.9h)
        val expectedStartX = (DEVICE_WIDTH * 0.5f).toInt()   // 660
        val expectedStartY = (DEVICE_HEIGHT * 0.2f).toInt()  // 424
        val expectedEndX = (DEVICE_WIDTH * 0.5f).toInt()     // 660
        val expectedEndY = (DEVICE_HEIGHT * 0.9f).toInt()    // 1908

        driver.swipe(SwipeDirection.DOWN, 500)

        verify(exactly = 1) {
            uiTest.uiInputSwipe(
                expectedStartX, expectedStartY,
                expectedEndX, expectedEndY,
                any()
            )
        }
    }

    @Test
    fun `swipe RIGHT uses correct ratio coordinates`() {
        // RIGHT: start=(0.1w,0.5h) → end=(0.9w,0.5h)
        val expectedStartX = (DEVICE_WIDTH * 0.1f).toInt()   // 132
        val expectedStartY = (DEVICE_HEIGHT * 0.5f).toInt()  // 1060
        val expectedEndX = (DEVICE_WIDTH * 0.9f).toInt()     // 1188
        val expectedEndY = (DEVICE_HEIGHT * 0.5f).toInt()    // 1060

        driver.swipe(SwipeDirection.RIGHT, 500)

        verify(exactly = 1) {
            uiTest.uiInputSwipe(
                expectedStartX, expectedStartY,
                expectedEndX, expectedEndY,
                any()
            )
        }
    }

    @Test
    fun `swipe LEFT uses correct ratio coordinates`() {
        // LEFT: start=(0.9w,0.5h) → end=(0.1w,0.5h)
        val expectedStartX = (DEVICE_WIDTH * 0.9f).toInt()   // 1188
        val expectedStartY = (DEVICE_HEIGHT * 0.5f).toInt()  // 1060
        val expectedEndX = (DEVICE_WIDTH * 0.1f).toInt()     // 132
        val expectedEndY = (DEVICE_HEIGHT * 0.5f).toInt()    // 1060

        driver.swipe(SwipeDirection.LEFT, 500)

        verify(exactly = 1) {
            uiTest.uiInputSwipe(
                expectedStartX, expectedStartY,
                expectedEndX, expectedEndY,
                any()
            )
        }
    }

    // =========================================================================
    // Task 5.4 — swipe(elementPoint, direction, durationMs)
    // =========================================================================

    @Test
    fun `swipe element UP keeps x, moves to 0_1h`() {
        val element = Point(660, 1000)
        val expectedEndY = (DEVICE_HEIGHT * 0.1f).toInt()  // 212

        driver.swipe(element, SwipeDirection.UP, 500)

        verify(exactly = 1) { uiTest.uiInputSwipe(660, 1000, 660, expectedEndY, any()) }
    }

    @Test
    fun `swipe element DOWN keeps x, moves to 0_9h`() {
        val element = Point(660, 1000)
        val expectedEndY = (DEVICE_HEIGHT * 0.9f).toInt()  // 1908

        driver.swipe(element, SwipeDirection.DOWN, 500)

        verify(exactly = 1) { uiTest.uiInputSwipe(660, 1000, 660, expectedEndY, any()) }
    }

    @Test
    fun `swipe element RIGHT keeps y, moves to 0_9w`() {
        val element = Point(300, 500)
        val expectedEndX = (DEVICE_WIDTH * 0.9f).toInt()  // 1188

        driver.swipe(element, SwipeDirection.RIGHT, 500)

        verify(exactly = 1) { uiTest.uiInputSwipe(300, 500, expectedEndX, 500, any()) }
    }

    @Test
    fun `swipe element LEFT keeps y, moves to 0_1w`() {
        val element = Point(1000, 500)
        val expectedEndX = (DEVICE_WIDTH * 0.1f).toInt()  // 132

        driver.swipe(element, SwipeDirection.LEFT, 500)

        verify(exactly = 1) { uiTest.uiInputSwipe(1000, 500, expectedEndX, 500, any()) }
    }

    // =========================================================================
    // Task 5.4 — scrollVertical()
    // =========================================================================

    @Test
    fun `scrollVertical delegates to swipe UP with 400ms`() {
        driver.scrollVertical()

        // scrollVertical → swipe(UP, 400) → swipe(start, end, 400)
        // UP: start=(0.5w, 0.5h) → end=(0.5w, 0.1h)
        val expectedStartX = (DEVICE_WIDTH * 0.5f).toInt()   // 660
        val expectedStartY = (DEVICE_HEIGHT * 0.5f).toInt()  // 1060
        val expectedEndX = (DEVICE_WIDTH * 0.5f).toInt()     // 660
        val expectedEndY = (DEVICE_HEIGHT * 0.1f).toInt()    // 212

        verify(exactly = 1) {
            uiTest.uiInputSwipe(
                expectedStartX, expectedStartY,
                expectedEndX, expectedEndY,
                any()
            )
        }
    }

    // =========================================================================
    // Task 5.5 — inputText + eraseText
    // =========================================================================

    @Test
    fun `inputText calls uiInputTextFocused with plain text`() {
        driver.inputText("hello")
        verify(exactly = 1) { uiTest.uiInputTextFocused("hello") }
    }

    @Test
    fun `inputText calls uiInputTextFocused with multi-word text`() {
        driver.inputText("hello world")
        verify(exactly = 1) { uiTest.uiInputTextFocused("hello world") }
    }

    @Test
    fun `inputText passes text containing special characters`() {
        driver.inputText("test@example.com")
        verify(exactly = 1) { uiTest.uiInputTextFocused("test@example.com") }
    }

    @Test
    fun `eraseText calls uiInputKey with del keycode n times`() {
        driver.eraseText(5)
        verify(exactly = 5) { uiTest.uiInputKey("2055") }
    }

    @Test
    fun `eraseText 0 times calls uiInputKey 0 times`() {
        driver.eraseText(0)
        verify(exactly = 0) { uiTest.uiInputKey(any()) }
    }

    @Test
    fun `eraseText 1 time calls uiInputKey exactly once`() {
        driver.eraseText(1)
        verify(exactly = 1) { uiTest.uiInputKey("2055") }
    }

    @Test
    fun `eraseText 3 sends three del keyEvents in sequence`() {
        driver.eraseText(3)
        verifySequence {
            uiTest.uiInputKey("2055")
            uiTest.uiInputKey("2055")
            uiTest.uiInputKey("2055")
        }
    }
}
