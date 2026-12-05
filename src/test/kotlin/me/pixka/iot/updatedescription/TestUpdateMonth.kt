package me.pixka.iot.updatedescription

import me.pixka.iot.run.SolarConfigParser
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import java.time.LocalDate
import java.time.YearMonth

@SpringBootTest
class TestUpdateMonth {


    @Test
    fun getDayofmonth() {

        val dateString = "2026-01-10"
        val date = LocalDate.parse(dateString) // expects yyyy-MM-dd (uppercase MM for month)

        val dayOfMonth: Int = date.dayOfMonth           // 10
        val daysInMonth: Int = date.lengthOfMonth()      // 31 (accounts for leap years)
        val yearMonthDays: Int = YearMonth.from(date).lengthOfMonth() // 31

        println("Day of month: $dayOfMonth")
        println("Days in month: $daysInMonth")
       val p = SolarConfigParser.parseRange("diff,-2174.7999264|rang,70|resetday,22|laststatus,201.5999754|lastreset,2026-11-22|lastted,0")

        println(p)
    }


    private val rangUpdateRegex = Regex("""\brang,[^|]+""")

    fun updateRangeValue(description: String?, newValue: Number): String? {
        if (description.isNullOrBlank()) {
            return description
        }
        return rangUpdateRegex.replace(description, "rang,$newValue")
    }

    @Test
    fun testUpdateRangeValue() {
        val description = "diff,-2174.7999264|rang,70|resetday,22|laststatus,201.5999754|lastreset,2026-11-22|lastted,0"
        var updated = updateRangeValue(description, 90)
        println(updated)
        updated = updateRangeValue(updated, 70)
        println(updated)
        updated = updateRangeValue(updated, 100)
        println(updated)


        // Output: diff,-2174.7999264|rang,90|resetday,22|laststatus,201.5999754|lastreset,2026-11-22|lastted,0
    }
}