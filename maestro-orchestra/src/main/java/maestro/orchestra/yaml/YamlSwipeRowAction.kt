package maestro.orchestra.yaml

import com.fasterxml.jackson.annotation.JsonCreator

data class YamlSwipeRowAction @JsonCreator constructor(
    val row: YamlElementSelectorUnion,
    val leftward: Boolean = true,
    val distance: Int = DEFAULT_DISTANCE,
    val label: String? = null,
    val optional: Boolean = false,
) {
    companion object {
        const val DEFAULT_DISTANCE = 200
    }
}
