package maestro

/** One keyframe of a pointer path: absolute screen point at a relative time (ms from gesture start). */
data class Keyframe(val timeMs: Long, val point: Point)

/** A single finger's timed path. pointerId is 0-based and unique within one performGesture call. */
data class PointerPath(val pointerId: Int, val keyframes: List<Keyframe>)
