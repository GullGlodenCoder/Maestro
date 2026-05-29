package maestro.device

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

internal class DeviceSpecHarmonyTest {

    @Test fun `harmony spec has sane defaults`() {
        val s = DeviceSpec.Harmony.DEFAULT
        assertThat(s.platform).isEqualTo(Platform.HARMONY)
        assertThat(s.deviceName).startsWith("Maestro_HARMONY_")
    }

    @Test fun `harmony osVersion parses harmony- prefix`() {
        val s = DeviceSpec.Harmony(model = "phone", os = "harmony-5")
        assertThat(s.osVersion).isEqualTo(5)
    }

    @Test fun `harmony deviceName includes model and os`() {
        val s = DeviceSpec.Harmony(model = "phone", os = "harmony-5")
        assertThat(s.deviceName).isEqualTo("Maestro_HARMONY_phone_harmony-5")
    }

    @Test fun `harmony rejects blank model`() {
        assertThrows<IllegalArgumentException> {
            DeviceSpec.Harmony(model = "", os = "harmony-5")
        }
    }

    @Test fun `harmony rejects blank os`() {
        assertThrows<IllegalArgumentException> {
            DeviceSpec.Harmony(model = "phone", os = "")
        }
    }
}
