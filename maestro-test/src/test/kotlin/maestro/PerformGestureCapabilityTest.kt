package maestro

import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import maestro.test.drivers.FakeDriver
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PerformGestureCapabilityTest {

    @Test
    fun `fake driver declares MULTITOUCH and records performGesture`() {
        val driver = FakeDriver()
        driver.open()
        assertThat(driver.capabilities()).contains(Capability.MULTITOUCH)

        val paths = listOf(
            PointerPath(0, listOf(Keyframe(0, Point(10, 10)), Keyframe(100, Point(20, 20))))
        )
        driver.performGesture(paths)
        driver.assertAnyEvent { it is FakeDriver.Event.PerformGesture && it.pointers == paths }
    }

    @Test
    fun `driver default performGesture throws Unsupported`() {
        val driver = mockk<Driver>()
        every { driver.name() } returns "spy"
        every { driver.performGesture(any()) } answers { callOriginal() }
        assertThrows<UnsupportedOperationException> { driver.performGesture(emptyList()) }
    }
}
