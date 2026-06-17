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

package maestro

enum class Edge { LEFT, RIGHT, TOP, BOTTOM }

object GestureGeometry {

    fun pinch(bounds: Bounds, out: Boolean, scale: Double, durationMs: Long): List<PointerPath> {
        val cx = bounds.x + bounds.width / 2
        val cy = bounds.y + bounds.height / 2
        val hx = (bounds.width / 2.0 * scale).toInt()
        val hy = (bounds.height / 2.0 * scale).toInt()
        val center = Point(cx, cy)
        val cornerA = Point(cx - hx, cy - hy)
        val cornerB = Point(cx + hx, cy + hy)
        return if (out) {
            listOf(line(0, center, cornerA, durationMs), line(1, center, cornerB, durationMs))
        } else {
            listOf(line(0, cornerA, center, durationMs), line(1, cornerB, center, durationMs))
        }
    }

    fun drag(from: Point, to: Point, dwellMs: Long, durationMs: Long): List<PointerPath> {
        val kf = mutableListOf(Keyframe(0, from))
        if (dwellMs > 0) kf += Keyframe(dwellMs, from)
        kf += Keyframe(dwellMs + durationMs, to)
        return listOf(PointerPath(0, kf))
    }

    fun pull(bounds: Bounds, distanceRatio: Double, durationMs: Long): List<PointerPath> {
        val x = bounds.x + bounds.width / 2
        val yStart = bounds.y + (bounds.height * 0.15).toInt()
        val yEnd = yStart + (bounds.height * distanceRatio).toInt()
        return listOf(line(0, Point(x, yStart), Point(x, yEnd), durationMs))
    }

    fun rowSwipe(row: Bounds, leftward: Boolean, distance: Int, durationMs: Long): List<PointerPath> {
        val y = row.y + row.height / 2
        val xStart = row.x + row.width / 2
        val xEnd = if (leftward) xStart - distance else xStart + distance
        return listOf(line(0, Point(xStart, y), Point(xEnd, y), durationMs))
    }

    fun edge(screen: Bounds, from: Edge, inset: Int, durationMs: Long): List<PointerPath> {
        val midY = screen.y + screen.height / 2
        val midX = screen.x + screen.width / 2
        val (a, b) = when (from) {
            Edge.LEFT -> Point(screen.x, midY) to Point(screen.x + inset, midY)
            Edge.RIGHT -> Point(screen.x + screen.width, midY) to Point(screen.x + screen.width - inset, midY)
            Edge.TOP -> Point(midX, screen.y) to Point(midX, screen.y + inset)
            Edge.BOTTOM -> Point(midX, screen.y + screen.height) to Point(midX, screen.y + screen.height - inset)
        }
        return listOf(line(0, a, b, durationMs))
    }

    private fun line(id: Int, a: Point, b: Point, durationMs: Long) =
        PointerPath(id, listOf(Keyframe(0, a), Keyframe(durationMs, b)))
}
