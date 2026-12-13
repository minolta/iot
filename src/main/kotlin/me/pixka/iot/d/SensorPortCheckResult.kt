package me.pixka.iot.d

data class SensorPortCheckResult(
    val sensorId: Long,
    val sensorName: String?,
    val ip: String,
    val port: String,
    val expectedValue: Int,
    val actualValue: Int?,
    val matched: Boolean,
    val error: String? = null
)