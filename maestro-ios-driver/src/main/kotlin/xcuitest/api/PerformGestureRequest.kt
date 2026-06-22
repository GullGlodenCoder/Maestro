package xcuitest.api

/** One keyframe of a pointer path: absolute screen point at a relative time (ms from gesture start). */
data class GestureKeyframe(
    val timeMs: Long,
    val x: Double,
    val y: Double,
)

/** A single finger's timed path. pointerId is 0-based and unique within one performGesture call. */
data class GesturePointer(
    val pointerId: Int,
    val keyframes: List<GestureKeyframe>,
)

/** Multi-touch gesture: replay N timed pointer paths. */
data class PerformGestureRequest(
    val pointers: List<GesturePointer>,
)
