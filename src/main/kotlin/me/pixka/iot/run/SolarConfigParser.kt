package me.pixka.iot.run

import java.math.BigDecimal

internal object SolarConfigParser {
    /** diff,-590 */
    private val diffPattern = Regex("""(?i)diff\s*,\s*(-?\d+(?:\.\d+)?)""")
    /** rang,200 or range,200 */
    private val rangePattern = Regex("""(?i)rang(?:e)?\s*,\s*(-?\d+(?:\.\d+)?)""")

    fun parseDiffOffset(description: String?): BigDecimal? {
        if (description.isNullOrBlank()) {
            return null
        }
        return diffPattern.find(description)?.groupValues?.get(1)?.toBigDecimalOrNull()
    }

    fun parseHlow(description: String?): BigDecimal? {
        if (description.isNullOrBlank()) {
            return null
        }
        return rangePattern.find(description)?.groupValues?.get(1)?.toBigDecimalOrNull()
    }
}
