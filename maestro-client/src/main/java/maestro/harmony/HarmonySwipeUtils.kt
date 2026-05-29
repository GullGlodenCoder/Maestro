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

package maestro.harmony

import maestro.Point
import kotlin.math.roundToInt

/**
 * Utility functions for HarmonyOS swipe operations.
 */
object HarmonySwipeUtils {

    private const val VELOCITY_MIN = 200
    private const val VELOCITY_MAX = 40000

    /**
     * Convert a swipe duration (ms) and distance (pixels) to a HarmonyOS uitest velocity (px/s).
     *
     * Formula: velocity = distance / (durationMs / 1000.0)
     * Clamped to [200, 40000] as per the uitest device constraints.
     *
     * @param start Swipe start point
     * @param end   Swipe end point
     * @param durationMs Duration of the swipe in milliseconds
     * @return velocity in px/s, clamped to [200, 40000]
     */
    fun toVelocity(start: Point, end: Point, durationMs: Long): Int {
        val distance = start.distance(end).toDouble()
        val durationSec = durationMs / 1000.0
        if (durationSec <= 0.0 || distance <= 0.0) return VELOCITY_MIN
        val velocity = (distance / durationSec).roundToInt()
        return velocity.coerceIn(VELOCITY_MIN, VELOCITY_MAX)
    }
}
