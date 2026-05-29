package maestro.device

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class PlatformTest {
    @Test fun `fromString resolves HarmonyOS case-insensitively`() {
        assertThat(Platform.fromString("HarmonyOS")).isEqualTo(Platform.HARMONY)
        assertThat(Platform.fromString("harmonyos")).isEqualTo(Platform.HARMONY)
    }
}
