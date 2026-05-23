package me.pixka.iot.o

import java.math.BigDecimal

data class SolarReadingResult(
    val success: Boolean,
    val epp: BigDecimal? = null,
    val epn: BigDecimal? = null,
    val ia: BigDecimal? = null,
    val ua: BigDecimal? = null,
    val raw: String? = null,
    val error: String? = null,
) {
    fun diff(): BigDecimal? {
        val export = epp ?: return null
        val now = epn ?: return null
        return export.subtract(now)
    }
}
