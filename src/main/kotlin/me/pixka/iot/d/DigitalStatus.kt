package me.pixka.iot.d
import com.fasterxml.jackson.annotation.JsonProperty

data class DigitalStatus(
    @JsonProperty("d1") val d1: Int = 0,
    @JsonProperty("d2") val d2: Int = 0,
    @JsonProperty("d3") val d3: Int = 0,
    @JsonProperty("d4") val d4: Int = 0,
    @JsonProperty("d5") val d5: Int = 0,
    @JsonProperty("d6") val d6: Int = 0,
    @JsonProperty("d7") val d7: Int = 0,
    @JsonProperty("d8") val d8: Int = 0
)

data class DualIpResult(
    val ip1: String,
    val status1: DigitalStatus?,
    val ip2: String,
    val status2: DigitalStatus?
)