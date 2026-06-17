package maestro

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class GestureGeometryTest {

    private val box = Bounds(x = 100, y = 100, width = 200, height = 400) // center (200, 300)

    @Test
    fun `pinch out produces 2 pointers spreading from center`() {
        val paths = GestureGeometry.pinch(box, out = true, scale = 1.0, durationMs = 300)
        assertThat(paths).hasSize(2)
        assertThat(paths[0].keyframes.first().point).isEqualTo(Point(200, 300))
        assertThat(paths[1].keyframes.first().point).isEqualTo(Point(200, 300))
        assertThat(paths[0].keyframes.last().point).isEqualTo(Point(100, 100)) // c - half
        assertThat(paths[1].keyframes.last().point).isEqualTo(Point(300, 500)) // c + half
    }

    @Test
    fun `drag has down, dwell, move, single pointer`() {
        val paths = GestureGeometry.drag(Point(10, 10), Point(90, 90), dwellMs = 200, durationMs = 300)
        assertThat(paths).hasSize(1)
        val kf = paths[0].keyframes
        assertThat(kf.first().point).isEqualTo(Point(10, 10))
        assertThat(kf.last().point).isEqualTo(Point(90, 90))
        assertThat(kf.last().timeMs).isEqualTo(500) // dwell + duration
        assertThat(kf.any { it.timeMs == 200L && it.point == Point(10, 10) }).isTrue() // dwell hold
    }

    @Test
    fun `pull moves downward by ratio of height`() {
        val paths = GestureGeometry.pull(box, distanceRatio = 0.6, durationMs = 400)
        val kf = paths.single().keyframes
        assertThat(kf.first().point.x).isEqualTo(200)
        assertThat(kf.last().point.y - kf.first().point.y).isEqualTo(240) // 0.6 * 400
    }

    @Test
    fun `rowSwipe left moves horizontally from row center`() {
        val row = Bounds(0, 50, 300, 80) // center (150, 90)
        val kf = GestureGeometry.rowSwipe(row, leftward = true, distance = 120, durationMs = 200).single().keyframes
        assertThat(kf.first().point).isEqualTo(Point(150, 90))
        assertThat(kf.last().point).isEqualTo(Point(30, 90))
    }

    @Test
    fun `edge from LEFT starts at x=0 and moves inward`() {
        val screen = Bounds(0, 0, 1080, 1920)
        val kf = GestureGeometry.edge(screen, Edge.LEFT, inset = 200, durationMs = 200).single().keyframes
        assertThat(kf.first().point.x).isEqualTo(0)
        assertThat(kf.last().point.x).isEqualTo(200)
    }
}
