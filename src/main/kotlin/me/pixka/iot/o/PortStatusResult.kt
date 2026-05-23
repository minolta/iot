package me.pixka.iot.o

data class PortStatusResult(
    val success: Boolean,
    val ports: Map<String, Int> = emptyMap(),
    val raw: String? = null,
    val error: String? = null,
)

data class PortJobCondition(
    val port: String,
    val expectedValue: Int,
    /** Optional config label after pipe, e.g. PALAlle in port,D6,0|PALAlle */
    val config: String? = null,
)
