package maestro.harmony

import com.google.common.truth.Truth.assertThat
import maestro.Point
import org.junit.jupiter.api.Test

/**
 * L1 pure-logic tests for [HarmonySwipeUtils.toVelocity].
 *
 * Task 5.1
 */
class HarmonySwipeUtilsTest {

    // -------------------------------------------------------------------------
    // toVelocity — normal cases
    // -------------------------------------------------------------------------

    @Test
    fun `toVelocity returns correct velocity for known distance and duration`() {
        // distance = 1000px (horizontal), duration = 500ms → velocity = 1000 / 0.5 = 2000 px/s
        val start = Point(0, 500)
        val end = Point(1000, 500)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 500)
        assertThat(velocity).isEqualTo(2000)
    }

    @Test
    fun `toVelocity returns correct velocity for diagonal swipe`() {
        // distance = sqrt(300^2+400^2) = 500px, duration = 1000ms → velocity = 500 px/s
        val start = Point(0, 0)
        val end = Point(300, 400)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 1000)
        assertThat(velocity).isEqualTo(500)
    }

    @Test
    fun `toVelocity returns correct velocity for vertical swipe`() {
        // distance = 600px, duration = 600ms → velocity = 1000 px/s
        val start = Point(500, 100)
        val end = Point(500, 700)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 600)
        assertThat(velocity).isEqualTo(1000)
    }

    // -------------------------------------------------------------------------
    // toVelocity — clamping at max (tiny duration → very high velocity)
    // -------------------------------------------------------------------------

    @Test
    fun `toVelocity clamps to 40000 when duration is tiny`() {
        // distance = 1000px, duration = 1ms → velocity = 1000000 px/s → clamp to 40000
        val start = Point(0, 500)
        val end = Point(1000, 500)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 1)
        assertThat(velocity).isEqualTo(40000)
    }

    @Test
    fun `toVelocity clamps to 40000 for zero duration`() {
        val start = Point(0, 0)
        val end = Point(1000, 0)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 0)
        assertThat(velocity).isEqualTo(200)  // zero duration uses min
    }

    // -------------------------------------------------------------------------
    // toVelocity — clamping at min (huge duration → very low velocity)
    // -------------------------------------------------------------------------

    @Test
    fun `toVelocity clamps to 200 when duration is huge`() {
        // distance = 100px, duration = 100000ms (100s) → velocity = 1 px/s → clamp to 200
        val start = Point(0, 0)
        val end = Point(100, 0)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 100_000)
        assertThat(velocity).isEqualTo(200)
    }

    @Test
    fun `toVelocity clamps to 200 for very small distance and large duration`() {
        val start = Point(0, 0)
        val end = Point(1, 0)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 10_000)
        assertThat(velocity).isEqualTo(200)
    }

    // -------------------------------------------------------------------------
    // toVelocity — boundary: result exactly at max or min is not clamped further
    // -------------------------------------------------------------------------

    @Test
    fun `toVelocity result exactly 40000 is not clamped`() {
        // distance = 40000px (extreme), duration = 1000ms → velocity = 40000 px/s
        val start = Point(0, 0)
        val end = Point(40000, 0)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 1000)
        assertThat(velocity).isEqualTo(40000)
    }

    @Test
    fun `toVelocity result exactly 200 is not clamped`() {
        // distance = 200px, duration = 1000ms → velocity = 200 px/s (at boundary, not clamped)
        val start = Point(0, 0)
        val end = Point(200, 0)
        val velocity = HarmonySwipeUtils.toVelocity(start, end, durationMs = 1000)
        assertThat(velocity).isEqualTo(200)
    }
}
