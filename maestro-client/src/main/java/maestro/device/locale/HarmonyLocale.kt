package maestro.device.locale

import maestro.device.Platform

/**
 * HarmonyOS device locale - fixed enum of supported BCP-47 locale combinations.
 */
enum class HarmonyLocale(override val code: String) : DeviceLocale {
    EN_US("en_US"),
    ZH_CN("zh_CN");

    override val displayName: String
        get() = DeviceLocale.getDisplayNameFromCode(code)

    override val languageCode: String
        get() = code.split("_", "-")[0]

    override val countryCode: String
        get() = code.split("_", "-")[1]

    override val platform: Platform = Platform.HARMONY

    companion object {
        /**
         * Gets all locale codes as a set.
         */
        val allCodes: Set<String>
            get() = entries.map { it.code }.toSet()

        /**
         * Gets all supported locales.
         */
        val all: List<HarmonyLocale>
            get() = entries.toList()

        /**
         * Finds a locale by its string representation.
         * Accepts both underscore and hyphen formats.
         *
         * @throws LocaleValidationException if not found
         */
        fun fromString(localeString: String): HarmonyLocale {
            return entries.find {
                it.code == localeString ||
                    it.code.replace("_", "-") == localeString ||
                    it.code.replace("-", "_") == localeString
            } ?: throw LocaleValidationException(
                "Failed to validate HarmonyOS device locale: $localeString. " +
                    "Here is a full list of supported locales: \n\n ${allCodes.joinToString(", ")}"
            )
        }

        /**
         * Validates if a locale string is valid for HarmonyOS.
         */
        fun isValid(localeString: String): Boolean {
            return entries.any {
                it.code == localeString ||
                    it.code.replace("_", "-") == localeString ||
                    it.code.replace("-", "_") == localeString
            }
        }

        /**
         * Finds a locale code given language and country codes.
         * @return Locale code if found (e.g., "en_US"), null otherwise
         */
        fun find(languageCode: String, countryCode: String): String? {
            val underscoreFormat = "${languageCode}_$countryCode"
            if (isValid(underscoreFormat)) {
                return underscoreFormat
            }
            val hyphenFormat = "$languageCode-$countryCode"
            if (isValid(hyphenFormat)) {
                return hyphenFormat
            }
            return null
        }
    }
}
