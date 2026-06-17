package maestro.orchestra.yaml

import com.fasterxml.jackson.annotation.JsonCreator

data class YamlPinch @JsonCreator constructor(
    val on: YamlElementSelectorUnion? = null,
    val out: Boolean = true,
    val scale: Double = 1.0,
    val duration: Long = DEFAULT_DURATION_IN_MILLIS,
    val label: String? = null,
    val optional: Boolean = false,
) {
    companion object {
        const val DEFAULT_DURATION_IN_MILLIS = 400L
    }
}
