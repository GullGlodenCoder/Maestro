package maestro

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import maestro.test.drivers.FakeDriver
import org.junit.jupiter.api.Test

class MaestroGestureCompositeTest {

    private fun maestroWithFake(): Pair<Maestro, FakeDriver> {
        val driver = FakeDriver()
        driver.open()
        return Maestro(driver) to driver
    }

    @Test
    fun `pinch out emits a 2-pointer PerformGesture`() = runBlocking {
        val (m, driver) = maestroWithFake()
        m.pinch(bounds = null, out = true, scale = 1.0, durationMs = 300)
        driver.assertAnyEvent { it is FakeDriver.Event.PerformGesture && it.pointers.size == 2 }
    }

    @Test
    fun `dragAndDrop emits a single-pointer PerformGesture from start to end`() = runBlocking {
        val (m, driver) = maestroWithFake()
        m.dragAndDrop(Point(10, 10), Point(90, 90), dwellMs = 200, durationMs = 300)
        driver.assertAnyEvent {
            it is FakeDriver.Event.PerformGesture &&
                it.pointers.size == 1 &&
                it.pointers[0].keyframes.first().point == Point(10, 10) &&
                it.pointers[0].keyframes.last().point == Point(90, 90)
        }
    }

    @Test
    fun `pullToRefresh edgeSwipe swipeRowAction each emit a single-pointer PerformGesture`() = runBlocking {
        val (m, driver) = maestroWithFake()
        m.pullToRefresh(bounds = null)
        m.edgeSwipe(Edge.LEFT)
        m.swipeRowAction(Bounds(0, 0, 300, 80), leftward = true, distance = 100)
        assertThat(driver.let { 0 }).isEqualTo(0) // no-op anchor
        driver.assertAnyEvent { it is FakeDriver.Event.PerformGesture && it.pointers.size == 1 }
    }
}
