package maestro.orchestra.yaml

import com.fasterxml.jackson.annotation.JsonCreator

data class YamlPullToRefresh @JsonCreator constructor(
    val on: YamlElementSelectorUnion? = null,
    val label: String? = null,
    val optional: Boolean = false,
)
