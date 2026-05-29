package maestro.harmony

import com.google.common.truth.Truth.assertThat
import maestro.KeyCode
import org.junit.jupiter.api.Test

/**
 * L1 pure-logic tests for [HarmonyKeyMap].
 *
 * Task 5.2
 */
class HarmonyKeyMapTest {

    // -------------------------------------------------------------------------
    // Named keys (sent by name, not numeric ID)
    // -------------------------------------------------------------------------

    @Test
    fun `BACK maps to Back`() {
        assertThat(HarmonyKeyMap.map(KeyCode.BACK)).isEqualTo("Back")
    }

    @Test
    fun `HOME maps to Home`() {
        assertThat(HarmonyKeyMap.map(KeyCode.HOME)).isEqualTo("Home")
    }

    @Test
    fun `POWER maps to Power`() {
        assertThat(HarmonyKeyMap.map(KeyCode.POWER)).isEqualTo("Power")
    }

    // -------------------------------------------------------------------------
    // Keyboard keys
    // -------------------------------------------------------------------------

    @Test
    fun `ENTER maps to numeric 2054`() {
        assertThat(HarmonyKeyMap.map(KeyCode.ENTER)).isEqualTo("2054")
    }

    @Test
    fun `BACKSPACE maps to numeric 2055`() {
        assertThat(HarmonyKeyMap.map(KeyCode.BACKSPACE)).isEqualTo("2055")
    }

    @Test
    fun `TAB maps to numeric 2049`() {
        assertThat(HarmonyKeyMap.map(KeyCode.TAB)).isEqualTo("2049")
    }

    @Test
    fun `ESCAPE maps to numeric 2070`() {
        assertThat(HarmonyKeyMap.map(KeyCode.ESCAPE)).isEqualTo("2070")
    }

    // -------------------------------------------------------------------------
    // Volume keys
    // -------------------------------------------------------------------------

    @Test
    fun `VOLUME_UP maps to numeric 16`() {
        assertThat(HarmonyKeyMap.map(KeyCode.VOLUME_UP)).isEqualTo("16")
    }

    @Test
    fun `VOLUME_DOWN maps to numeric 17`() {
        assertThat(HarmonyKeyMap.map(KeyCode.VOLUME_DOWN)).isEqualTo("17")
    }

    // -------------------------------------------------------------------------
    // Remote D-pad
    // -------------------------------------------------------------------------

    @Test
    fun `REMOTE_UP maps to numeric 2083`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_UP)).isEqualTo("2083")
    }

    @Test
    fun `REMOTE_DOWN maps to numeric 2084`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_DOWN)).isEqualTo("2084")
    }

    @Test
    fun `REMOTE_LEFT maps to numeric 2085`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_LEFT)).isEqualTo("2085")
    }

    @Test
    fun `REMOTE_RIGHT maps to numeric 2086`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_RIGHT)).isEqualTo("2086")
    }

    @Test
    fun `REMOTE_CENTER maps to numeric 2087`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_CENTER)).isEqualTo("2087")
    }

    // -------------------------------------------------------------------------
    // Media keys
    // -------------------------------------------------------------------------

    @Test
    fun `REMOTE_PLAY_PAUSE maps to numeric 2076`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_PLAY_PAUSE)).isEqualTo("2076")
    }

    @Test
    fun `REMOTE_STOP maps to numeric 2077`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_STOP)).isEqualTo("2077")
    }

    @Test
    fun `REMOTE_NEXT maps to numeric 2079`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_NEXT)).isEqualTo("2079")
    }

    @Test
    fun `REMOTE_PREVIOUS maps to numeric 2078`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_PREVIOUS)).isEqualTo("2078")
    }

    @Test
    fun `REMOTE_REWIND maps to numeric 2082`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_REWIND)).isEqualTo("2082")
    }

    @Test
    fun `REMOTE_FAST_FORWARD maps to numeric 2080`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_FAST_FORWARD)).isEqualTo("2080")
    }

    // -------------------------------------------------------------------------
    // Remote menu / system nav / buttons
    // -------------------------------------------------------------------------

    @Test
    fun `REMOTE_MENU maps to numeric 2114`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_MENU)).isEqualTo("2114")
    }

    @Test
    fun `REMOTE_BUTTON_A maps to numeric 2096`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_BUTTON_A)).isEqualTo("2096")
    }

    @Test
    fun `REMOTE_BUTTON_B maps to numeric 2097`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_BUTTON_B)).isEqualTo("2097")
    }

    @Test
    fun `REMOTE_SYSTEM_NAVIGATION_UP maps to numeric 2090`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_SYSTEM_NAVIGATION_UP)).isEqualTo("2090")
    }

    @Test
    fun `REMOTE_SYSTEM_NAVIGATION_DOWN maps to numeric 2091`() {
        assertThat(HarmonyKeyMap.map(KeyCode.REMOTE_SYSTEM_NAVIGATION_DOWN)).isEqualTo("2091")
    }

    // -------------------------------------------------------------------------
    // TV keys
    // -------------------------------------------------------------------------

    @Test
    fun `TV_INPUT maps to numeric 2198`() {
        assertThat(HarmonyKeyMap.map(KeyCode.TV_INPUT)).isEqualTo("2198")
    }

    @Test
    fun `TV_INPUT_HDMI_1 maps to numeric 2236`() {
        assertThat(HarmonyKeyMap.map(KeyCode.TV_INPUT_HDMI_1)).isEqualTo("2236")
    }

    @Test
    fun `TV_INPUT_HDMI_2 maps to numeric 2237`() {
        assertThat(HarmonyKeyMap.map(KeyCode.TV_INPUT_HDMI_2)).isEqualTo("2237")
    }

    @Test
    fun `TV_INPUT_HDMI_3 maps to numeric 2238`() {
        assertThat(HarmonyKeyMap.map(KeyCode.TV_INPUT_HDMI_3)).isEqualTo("2238")
    }

    // -------------------------------------------------------------------------
    // LOCK
    // -------------------------------------------------------------------------

    @Test
    fun `LOCK maps to Power`() {
        assertThat(HarmonyKeyMap.map(KeyCode.LOCK)).isEqualTo("Power")
    }

    // -------------------------------------------------------------------------
    // Full coverage — all KeyCode values must have a mapping
    // -------------------------------------------------------------------------

    @Test
    fun `all KeyCode values have a mapping`() {
        for (code in KeyCode.values()) {
            val result = runCatching { HarmonyKeyMap.map(code) }
            assertThat(result.isSuccess).isTrue()
        }
    }
}
