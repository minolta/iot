package me.pixka.iot.o

import java.math.BigDecimal

data class SolarCheckResult(
    val canRun: Boolean,
    val status: String? = null,
    val diff: BigDecimal? = null,
    val statusValue: BigDecimal? = null,
    val hlow: BigDecimal? = null,
    val reading: SolarReadingResult? = null,
    val error: String? = null,
)

data class SolarRunState(
    val canRun: Boolean = false,
    val status: String? = null,
    val statusValue: BigDecimal? = null,
    val hlow: BigDecimal? = null,
    val checkJobId: Long? = null,
)
