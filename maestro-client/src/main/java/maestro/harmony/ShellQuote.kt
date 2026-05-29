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
 * Wrap [s] in single-quotes for the device shell, escaping any embedded
 * single-quote characters using the `'\''` technique:
 *
 * - Close the current single-quoted segment: `'`
 * - Emit a backslash-quoted single-quote: `\'`
 * - Open a new single-quoted segment: `'`
 *
 * This is the single authoritative implementation for all HarmonyOS `hdc shell`
 * command arguments. It is shared by [UiTestCli], [HarmonyDriver], and
 * [HarmonyAppManager] so that shell-special characters (?, &, ;, space, etc.)
 * in URLs, launch-arg values, and bundle/appId strings never break the command.
 *
 * Examples:
 * - `hello world`              → `'hello world'`
 * - `it's`                     → `'it'\''s'`
 * - `https://x.com/?a=1&b=2`  → `'https://x.com/?a=1&b=2'`
 */
fun shellQuote(s: String): String {
    val escaped = s.replace("'", "'\\''")
    return "'$escaped'"
}
