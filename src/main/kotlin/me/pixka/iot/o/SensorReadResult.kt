package me.pixka.iot.o

import java.math.BigDecimal

data class SensorReadResult(
    val jobSensorId: Long? = null,
    val deviceId: Long? = null,
    val deviceName: String? = null,
    val sensorType: String? = null,
    val success: Boolean = false,
    val h: BigDecimal? = null,
    val t: BigDecimal? = null,
    val v: BigDecimal? = null,
    val i: BigDecimal? = null,
    val p: BigDecimal? = null,
    val psi: BigDecimal? = null,
    val raw: String? = null,
    val error: String? = null,
)
