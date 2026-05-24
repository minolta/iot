package me.pixka.iot.run

import java.math.BigDecimal
import java.time.LocalDate

internal object SolarConfigParser {
    /** diff,-590 */
    private val diffPattern = Regex("""(?i)diff\s*,\s*(-?\d+(?:\.\d+)?)""")
    /** rang,200 or range,200 */
    private val rangePattern = Regex("""(?i)rang(?:e)?\s*,\s*(-?\d+(?:\.\d+)?)""")
    /** readv,2 or vbatt,2 */
    private val readVDevicePattern = Regex("""(?i)(?:readv|vbatt)\s*,\s*(\d+)""")
    /** notrun,10,11,12 */
    private val notRunPattern = Regex("""(?i)notrun\s*,\s*([\d,\s]+)""")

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

    fun parseReadVDeviceId(description: String?): Long? {
        if (description.isNullOrBlank()) {
            return null
        }
        return readVDevicePattern.find(description)?.groupValues?.get(1)?.toLongOrNull()
    }

    fun parseNotRunDays(description: String?): Set<Int> {
        if (description.isNullOrBlank()) {
            return emptySet()
        }
        val match = notRunPattern.find(description) ?: return emptySet()
        return match.groupValues[1].split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..31 }
            .toSet()
    }

    fun isNotRunDay(description: String?, dayOfMonth: Int = LocalDate.now().dayOfMonth): Boolean =
        dayOfMonth in parseNotRunDays(description)
}
