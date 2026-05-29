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

import java.io.File
import java.nio.file.Files

/**
 * Wraps [HdcClient] to expose HarmonyOS `uitest` commands.
 *
 * All command strings follow the P0 device facts verbatim:
 *   - `uitest dumpLayout -p <path>`
 *   - `screenCap -p <path>`
 *   - `uitest uiInput click/longClick/doubleClick <x> <y>`
 *   - `uitest uiInput swipe <x1> <y1> <x2> <y2> <velocity>`  (velocity in px/s)
 *   - `uitest uiInput inputText <x> <y> <text>`
 *   - `uitest uiInput text <text>`
 *   - `uitest uiInput keyEvent <key>`
 *
 * Note: ms→velocity conversion is NOT done here — callers supply velocity directly.
 * Text arguments are single-quote-escaped so that spaces and shell-special characters
 * reach the device intact (P5 I3 fix).
 */
class UiTestCli(private val hdc: HdcClient) {

    private companion object {
        const val DUMP_REMOTE_PATH = "/data/local/tmp/maestro_dump.json"
        const val SCREENCAP_REMOTE_PATH = "/data/local/tmp/maestro_screen.png"

        /**
         * Wrap [text] in single-quotes for the device shell, escaping any embedded
         * single-quote characters using the `'\''` technique:
         *
         * - Close the current single-quoted segment: `'`
         * - Emit a backslash-quoted single-quote: `\'`
         * - Open a new single-quoted segment: `'`
         *
         * Examples:
         * - `hello world`  → `'hello world'`
         * - `it's`        → `'it'\''s'`
         * - `say "hi"`   → `'say "hi"'`
         */
        fun shellQuote(text: String): String {
            val escaped = text.replace("'", "'\\''")
            return "'$escaped'"
        }
    }

    /**
     * Dump the current UI layout and return the JSON text.
     * Uses `uitest dumpLayout -p <path>` then `file recv`.
     */
    fun dumpLayout(): String {
        hdc.shell("uitest dumpLayout -p $DUMP_REMOTE_PATH")
        val local = Files.createTempFile("maestro_dump", ".json").toFile()
        try {
            hdc.fileRecv(DUMP_REMOTE_PATH, local)
            return local.readText()
        } finally {
            local.delete()
        }
    }

    /**
     * Dump the per-window UI layout and return the raw JSON text.
     *
     * Uses `uitest dumpLayout -i -p <path>` which produces a JSON **array** of
     * window objects, one entry per window (including the IME window when the
     * soft keyboard is open). The default (merged) dump does NOT include the IME
     * window — this variant is required for [HarmonyDriver.isKeyboardVisible].
     *
     * Example output when the keyboard is open:
     * ```json
     * [
     *   {"bundleName":"com.example.app","children":[…]},
     *   {"bundleName":"com.huawei.hmos.inputmethod","children":[…]}
     * ]
     * ```
     */
    fun dumpLayoutPerWindow(): String {
        hdc.shell("uitest dumpLayout -i -p $DUMP_REMOTE_PATH")
        val local = Files.createTempFile("maestro_dump_pw", ".json").toFile()
        try {
            hdc.fileRecv(DUMP_REMOTE_PATH, local)
            return local.readText()
        } finally {
            local.delete()
        }
    }

    /**
     * Capture a screenshot and return the PNG bytes.
     * Uses `screenCap -p <path>` then `file recv`.
     */
    fun screenCap(): ByteArray {
        hdc.shell("uitest screenCap -p $SCREENCAP_REMOTE_PATH")
        val local = Files.createTempFile("maestro_screen", ".png").toFile()
        try {
            hdc.fileRecv(SCREENCAP_REMOTE_PATH, local)
            return local.readBytes()
        } finally {
            local.delete()
        }
    }

    /** `uitest uiInput click <x> <y>` */
    fun uiInputClick(x: Int, y: Int) {
        hdc.shell("uitest uiInput click $x $y")
    }

    /** `uitest uiInput longClick <x> <y>` */
    fun uiInputLongClick(x: Int, y: Int) {
        hdc.shell("uitest uiInput longClick $x $y")
    }

    /** `uitest uiInput doubleClick <x> <y>` */
    fun uiInputDoubleClick(x: Int, y: Int) {
        hdc.shell("uitest uiInput doubleClick $x $y")
    }

    /**
     * `uitest uiInput swipe <x1> <y1> <x2> <y2> <velocity>`
     *
     * @param velocity swipe velocity in px/s (200–40000, default 600). Callers are responsible
     *   for any ms→velocity conversion (e.g. HarmonyDriver in P5).
     */
    fun uiInputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, velocity: Int = 600) {
        hdc.shell("uitest uiInput swipe $x1 $y1 $x2 $y2 $velocity")
    }

    /**
     * `uitest uiInput inputText <x> <y> <text>`
     *
     * [text] is single-quote-escaped via [shellQuote] so that spaces and shell-special
     * characters reach the device intact (P5 I3).
     */
    fun uiInputText(x: Int, y: Int, text: String) {
        hdc.shell("uitest uiInput inputText $x $y ${shellQuote(text)}")
    }

    /**
     * `uitest uiInput text <text>` — sends text to the currently focused element.
     *
     * [text] is single-quote-escaped via [shellQuote] so that spaces and shell-special
     * characters reach the device intact (P5 I3).
     */
    fun uiInputTextFocused(text: String) {
        hdc.shell("uitest uiInput text ${shellQuote(text)}")
    }

    /** `uitest uiInput keyEvent <key>` */
    fun uiInputKey(key: String) {
        hdc.shell("uitest uiInput keyEvent $key")
    }
}
