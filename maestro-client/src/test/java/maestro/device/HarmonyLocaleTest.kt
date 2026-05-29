package maestro.device

import com.google.common.truth.Truth.assertThat
import maestro.device.locale.HarmonyLocale
import maestro.device.locale.LocaleValidationException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class HarmonyLocaleTest {
    @Test fun `fromString resolves en_US`() {
        assertThat(HarmonyLocale.fromString("en_US").code).isEqualTo("en_US")
    }

    @Test fun `fromString resolves zh_CN`() {
        assertThat(HarmonyLocale.fromString("zh_CN").code).isEqualTo("zh_CN")
    }

    @Test fun `fromString accepts hyphen format`() {
        assertThat(HarmonyLocale.fromString("en-US").code).isEqualTo("en_US")
    }

    @Test fun `allCodes contains en_US and zh_CN`() {
        assertThat(HarmonyLocale.allCodes).containsAtLeast("en_US", "zh_CN")
    }

    @Test fun `find returns locale code for valid combination`() {
        assertThat(HarmonyLocale.find("en", "US")).isEqualTo("en_US")
    }

    @Test fun `find returns null for unsupported combination`() {
        assertThat(HarmonyLocale.find("xx", "YY")).isNull()
    }

    @Test fun `fromString throws for unknown locale`() {
        assertThrows<LocaleValidationException> { HarmonyLocale.fromString("xx_YY") }
    }
}
