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

/**
 * Splits a raw byte stream into JPEG frames delimited by SOI (`FF D8`) / EOI (`FF D9`)
 * markers — the framing the HarmonyOS uitest daemon uses for `startCaptureScreen`.
 *
 * Stateful: carries partial frames between [feed] calls. Mirrors hmdriver2's
 * `_record_worker` buffer logic.
 *
 * Assumes frames contain no embedded JPEGs (daemon screen captures carry no EXIF/JFIF
 * thumbnails), so a bare marker scan is sufficient — same assumption hmdriver2 ships with.
 */
class JpegFrameSplitter {

    private var pending = ByteArray(0)

    /** Feed a raw [chunk]; returns every complete JPEG frame now available, in order. */
    fun feed(chunk: ByteArray): List<ByteArray> {
        pending += chunk
        val frames = mutableListOf<ByteArray>()
        while (true) {
            val start = indexOfMarker(pending, 0xD8)
            if (start == -1) break
            val end = indexOfMarker(pending, 0xD9, fromIndex = start + 2)
            if (end == -1) {
                // Incomplete frame: drop garbage before SOI, keep the rest pending.
                if (start > 0) pending = pending.copyOfRange(start, pending.size)
                return frames
            }
            frames.add(pending.copyOfRange(start, end + 2))
            pending = pending.copyOfRange(end + 2, pending.size)
        }
        return frames
    }

    /** Index of `FF <second>` in [bytes] at or after [fromIndex], or -1. */
    private fun indexOfMarker(bytes: ByteArray, second: Int, fromIndex: Int = 0): Int {
        for (i in fromIndex until bytes.size - 1) {
            if (bytes[i] == 0xFF.toByte() && bytes[i + 1] == second.toByte()) return i
        }
        return -1
    }
}
