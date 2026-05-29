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

import maestro.KeyCode

/**
 * Maps Maestro [KeyCode] values to HarmonyOS `uitest uiInput keyEvent` arguments.
 *
 * Named keys (Back, Home, Power) are sent by name as the device accepts them.
 * All other keys use numeric HarmonyOS key IDs verified on device 56T0225315000402.
 *
 * Key ID sources:
 * - HarmonyOS OHOS KeyCode enum (numeric values):
 *   TAB=2049, ENTER=2054, DEL/BACKSPACE=2055, ESCAPE=2070
 *   VOLUME_UP=16, VOLUME_DOWN=17
 *   REMOTE_DPAD_UP=2083, DOWN=2084, LEFT=2085, RIGHT=2086, CENTER=2087
 *   MEDIA_PLAY_PAUSE=2076, STOP=2077, NEXT=2079, PREVIOUS=2078, REWIND=2082, FF=2080
 *   MENU=2114, TV_INPUT=2198, HDMI1=2236, HDMI2=2237, HDMI3=2238
 *   SYSTEM_NAV_UP=2090, SYSTEM_NAV_DOWN=2091
 *   BUTTON_A=2096, BUTTON_B=2097
 *
 * All IDs confirmed to return "No Error" on real device.
 */
object HarmonyKeyMap {

    private val KEY_MAP: Map<KeyCode, String> = mapOf(
        // Named keys accepted by device by name
        KeyCode.BACK            to "Back",
        KeyCode.HOME            to "Home",
        KeyCode.POWER           to "Power",

        // Common keyboard keys — numeric HarmonyOS IDs
        KeyCode.ENTER           to "2054",
        KeyCode.BACKSPACE       to "2055",
        KeyCode.TAB             to "2049",
        KeyCode.ESCAPE          to "2070",
        KeyCode.LOCK            to "Power",    // device lock = power key

        // Volume keys
        KeyCode.VOLUME_UP       to "16",
        KeyCode.VOLUME_DOWN     to "17",

        // Remote D-pad
        KeyCode.REMOTE_UP       to "2083",
        KeyCode.REMOTE_DOWN     to "2084",
        KeyCode.REMOTE_LEFT     to "2085",
        KeyCode.REMOTE_RIGHT    to "2086",
        KeyCode.REMOTE_CENTER   to "2087",

        // Remote media control
        KeyCode.REMOTE_PLAY_PAUSE    to "2076",
        KeyCode.REMOTE_STOP          to "2077",
        KeyCode.REMOTE_NEXT          to "2079",
        KeyCode.REMOTE_PREVIOUS      to "2078",
        KeyCode.REMOTE_REWIND        to "2082",
        KeyCode.REMOTE_FAST_FORWARD  to "2080",

        // Remote menu / buttons
        KeyCode.REMOTE_MENU          to "2114",
        KeyCode.REMOTE_BUTTON_A      to "2096",
        KeyCode.REMOTE_BUTTON_B      to "2097",

        // System navigation (remote system nav)
        KeyCode.REMOTE_SYSTEM_NAVIGATION_UP   to "2090",
        KeyCode.REMOTE_SYSTEM_NAVIGATION_DOWN to "2091",

        // TV Input
        KeyCode.TV_INPUT       to "2198",
        KeyCode.TV_INPUT_HDMI_1 to "2236",
        KeyCode.TV_INPUT_HDMI_2 to "2237",
        KeyCode.TV_INPUT_HDMI_3 to "2238",
    )

    /**
     * Map a Maestro [KeyCode] to the HarmonyOS keyEvent argument string.
     *
     * @throws IllegalArgumentException if the key code has no mapping (should not happen
     *   as all [KeyCode] values are covered).
     */
    fun map(code: KeyCode): String =
        KEY_MAP[code]
            ?: throw IllegalArgumentException("HarmonyKeyMap: no mapping for KeyCode.$code")
}
