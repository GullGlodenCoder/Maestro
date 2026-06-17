package maestro.orchestra.yaml

import com.fasterxml.jackson.annotation.JsonCreator

data class YamlDragAndDrop @JsonCreator constructor(
    val from: YamlElementSelectorUnion,
    val to: YamlElementSelectorUnion,
    val dwellMs: Long = DEFAULT_DWELL_IN_MILLIS,
    val duration: Long = DEFAULT_DURATION_IN_MILLIS,
    val label: String? = null,
    val optional: Boolean = false,
) {
    companion object {
        const val DEFAULT_DWELL_IN_MILLIS = 200L
        const val DEFAULT_DURATION_IN_MILLIS = 400L
    }
}
