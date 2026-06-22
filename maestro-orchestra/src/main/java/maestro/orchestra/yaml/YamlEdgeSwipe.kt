package maestro.orchestra.yaml

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonFormat
import maestro.Edge

data class YamlEdgeSwipe @JsonCreator constructor(
    @JsonFormat(with = [JsonFormat.Feature.ACCEPT_CASE_INSENSITIVE_PROPERTIES])
    val from: Edge = Edge.LEFT,
    val label: String? = null,
    val optional: Boolean = false,
)
