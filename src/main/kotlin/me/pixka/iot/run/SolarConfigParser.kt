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

    /** resetday,22 */
    private val resetDayPattern = Regex("""(?i)resetday\s*,\s*(\d+)""")

    /** lastreset,2026-08-10 */
    private val lastResetPattern = Regex("""(?i)lastreset\s*,\s*(\d{4}-\d{2}-\d{2})""")

    /** laststatus,200 */
    private val lastStatusPattern = Regex("""(?i)laststatus\s*,\s*(-?\d+(?:\.\d+)?)""")

    /** lastted,123.45 or peated,123.45 */
    private val lastTedPattern = Regex("""(?i)(?:lastted|peated)\s*,\s*(-?\d+(?:\.\d+)?)""")


    fun parseRange(description: String?): Any? {
        if (description.isNullOrBlank()) {
            return null
        }
        val r = rangePattern.find(description)?.groupValues?.get(1) ?: return null

        return r
    }

    private val rangUpdateRegex = Regex("""\brang,[^|]+""")

    fun updateRangeValue(description: String, newValue: Number): String {
        if (description.isNullOrBlank()) {
            return description
        }
        return rangUpdateRegex.replace(description, "rang,$newValue")
    }

    /**
     * ถ้าวันของเดือนคือ 31 return 30
     * นอกนั้น 15
     */
    fun getDaysOfmounth(): Int {
        val days = LocalDate.now().dayOfMonth

        if (days == 31) {

            return 15

        }

        return 30
    }

    fun parseLastReset(description: String?): LocalDate? {
        if (description.isNullOrBlank()) {
            return null
        }
        val dateStr = lastResetPattern.find(description)?.groupValues?.get(1) ?: return null
        return try {
            LocalDate.parse(dateStr)
        } catch (_: Exception) {
            null
        }
    }

    fun parseResetDay(description: String?): Int? {
        if (description.isNullOrBlank()) {
            return null
        }
        return resetDayPattern.find(description)?.groupValues?.get(1)?.toIntOrNull()
    }

    fun updateDiffOffset(description: String, newDiff: BigDecimal): String {
        val match = diffPattern.find(description)
        return if (match != null) {
            description.replaceRange(match.groups[1]!!.range, formatDecimal(newDiff))
        } else {
            if (description.isEmpty()) {
                "diff,${formatDecimal(newDiff)}"
            } else {
                "$description|diff,${formatDecimal(newDiff)}"
            }
        }
    }

    fun updateLastStatus(description: String, statusValue: BigDecimal): String {
        val match = lastStatusPattern.find(description)
        return if (match != null) {
            description.replaceRange(match.groups[1]!!.range, formatDecimal(statusValue))
        } else {
            if (description.isEmpty()) {
                "laststatus,${formatDecimal(statusValue)}"
            } else {
                "$description|laststatus,${formatDecimal(statusValue)}"
            }
        }
    }

    fun updateLastReset(description: String, date: LocalDate): String {
        val match = lastResetPattern.find(description)
        val dateStr = date.toString()
        return if (match != null) {
            description.replaceRange(match.groups[1]!!.range, dateStr)
        } else {
            if (description.isEmpty()) {
                "lastreset,$dateStr"
            } else {
                "$description|lastreset,$dateStr"
            }
        }
    }

    private fun formatDecimal(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()

    fun parseLastStatus(description: String?): BigDecimal? {
        if (description.isNullOrBlank()) {
            return null
        }
        return lastStatusPattern.find(description)?.groupValues?.get(1)?.toBigDecimalOrNull()
    }

    fun parseLastTed(description: String?): BigDecimal? {
        if (description.isNullOrBlank()) {
            return null
        }
        return lastTedPattern.find(description)?.groupValues?.get(1)?.toBigDecimalOrNull()
    }

    fun updateLastTed(description: String, lastTed: BigDecimal): String {
        val match = lastTedPattern.find(description)
        return if (match != null) {
            description.replaceRange(match.groups[1]!!.range, formatDecimal(lastTed))
        } else {
            if (description.isEmpty()) {
                "lastted,${formatDecimal(lastTed)}"
            } else {
                "$description|lastted,${formatDecimal(lastTed)}"
            }
        }
    }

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
