package me.pixka.iot.s

import me.pixka.iot.d.Job
import me.pixka.iot.o.SolarReadingResult
import me.pixka.iot.r.JobRepository
import me.pixka.iot.run.SolarConfigParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.times
import java.math.BigDecimal

class SolarServiceTest {

    private val deviceSolarReader = mock(DeviceSolarReader::class.java)
    private val readVDataService = mock(ReadVDataService::class.java)
    private val jobRepository = mock(JobRepository::class.java)
    private val systemConfigService = mock(SystemConfigService::class.java)

    private val service = SolarService(deviceSolarReader, readVDataService, jobRepository,systemConfigService)

    @Test
    fun `parseResetDay parses correctly`() {
        assertEquals(22, SolarConfigParser.parseResetDay("resetday,22|diff,-1000"))
        assertEquals(null, SolarConfigParser.parseResetDay("diff,-1000"))
    }

    @Test
    fun `parseLastStatus parses correctly`() {
        assertEquals(BigDecimal("200"), SolarConfigParser.parseLastStatus("resetday,22|diff,-1000|laststatus,200"))
        assertEquals(null, SolarConfigParser.parseLastStatus("diff,-1000"))
    }

    @Test
    fun `updateDiffOffset updates or appends correctly`() {
        assertEquals("resetday,22|diff,-1200", SolarConfigParser.updateDiffOffset("resetday,22|diff,-1000", BigDecimal("-1200")))
        assertEquals("diff,500", SolarConfigParser.updateDiffOffset("", BigDecimal("500")))
    }

    @Test
    fun `updateLastStatus updates or appends correctly`() {
        assertEquals("resetday,22|diff,-1000|laststatus,200", SolarConfigParser.updateLastStatus("resetday,22|diff,-1000", BigDecimal("200")))
        assertEquals("laststatus,200", SolarConfigParser.updateLastStatus("", BigDecimal("200")))
    }

    @Test
    fun `parseLastReset parses correctly`() {
        assertEquals(java.time.LocalDate.parse("2026-08-10"), SolarConfigParser.parseLastReset("resetday,22|lastreset,2026-08-10|diff,-1000"))
        assertEquals(null, SolarConfigParser.parseLastReset("diff,-1000"))
    }

    @Test
    fun `updateLastReset updates or appends correctly`() {
        val today = java.time.LocalDate.now()
        assertEquals("resetday,22|diff,-1000|lastreset,$today", SolarConfigParser.updateLastReset("resetday,22|diff,-1000", today))
        assertEquals("resetday,22|diff,-1000|lastreset,$today", SolarConfigParser.updateLastReset("resetday,22|diff,-1000|lastreset,2026-08-10", today))
    }

    @Test
    fun `evaluate does not update DB if no resetday in description`() {
        val job = Job(description = "diff,-1000|rang,200")
        val reading = SolarReadingResult(success = true, epp = BigDecimal("1200"), epn = BigDecimal("0"))

        val result = service.evaluate(job, reading, dayOfMonth = 22)

        assertEquals(BigDecimal("200"), result.statusValue)
        verifyNoInteractions(jobRepository)
    }

    @Test
    fun `evaluate does not update DB if resetday does not match current day`() {
        val job = Job(description = "resetday,22|diff,-1000|rang,200")
        val reading = SolarReadingResult(success = true, epp = BigDecimal("1200"), epn = BigDecimal("0"))

        val result = service.evaluate(job, reading, dayOfMonth = 21)

        assertEquals(BigDecimal("200"), result.statusValue)
        verifyNoInteractions(jobRepository)
    }

    @Test
    fun `evaluate updates DB on resetday when statusValue is non-zero (negative diff)`() {
        val today = java.time.LocalDate.now()
        val job = Job(id = 1L, description = "resetday,22|diff,-1000|rang,200")
        val reading = SolarReadingResult(success = true, epp = BigDecimal("1200"), epn = BigDecimal("0"))

        val result = service.evaluate(job, reading, dayOfMonth = 22)

        // diffOffset = -1000, statusValue = 200, reset day matches.
        // newDiffOffset = -1000 - 200 = -1200.
        // new statusValue = 1200 + (-1200) = 0.
        assertEquals(BigDecimal("0"), result.statusValue)
        assertEquals("resetday,22|diff,-1200|rang,200|laststatus,200|lastreset,$today", job.description)
        verify(jobRepository, times(1)).saveAndFlush(job)
    }

    @Test
    fun `evaluate updates DB on resetday when statusValue is non-zero (positive diff)`() {
        val today = java.time.LocalDate.now()
        val job = Job(id = 1L, description = "resetday,22|diff,1000|rang,200")
        val reading = SolarReadingResult(success = true, epp = BigDecimal("1200"), epn = BigDecimal("0"))

        val result = service.evaluate(job, reading, dayOfMonth = 22)

        // diffOffset = 1000, statusValue = 2200, reset day matches.
        // newDiffOffset = 1000 + 2200 = 3200.
        // new statusValue = 1200 + 3200 = 4400.
        assertEquals(BigDecimal("4400"), result.statusValue)
        assertEquals("resetday,22|diff,3200|rang,200|laststatus,2200|lastreset,$today", job.description)
        verify(jobRepository, times(1)).saveAndFlush(job)
    }

    @Test
    fun `evaluate suppresses reset if already reset today or yesterday`() {
        val today = java.time.LocalDate.now()
        val job = Job(id = 1L, description = "resetday,22|diff,-1000|rang,200|lastreset,$today")
        val reading = SolarReadingResult(success = true, epp = BigDecimal("1200"), epn = BigDecimal("0"))

        val result = service.evaluate(job, reading, dayOfMonth = 22)

        // Reset suppressed because lastreset is today
        assertEquals(BigDecimal("200"), result.statusValue)
        verifyNoInteractions(jobRepository)
    }

    @Test
    fun `evaluate saves lastreset on resetday even if newDiffOffset is same as diffOffset`() {
        val today = java.time.LocalDate.now()
        val job = Job(id = 1L, description = "resetday,22|diff,-1000|rang,200")
        // statusValue = 0, so newDiffOffset = -1000 - 0 = -1000
        val reading = SolarReadingResult(success = true, epp = BigDecimal("1000"), epn = BigDecimal("0"))

        val result = service.evaluate(job, reading, dayOfMonth = 22)

        assertEquals(BigDecimal("0"), result.statusValue)
        assertEquals("resetday,22|diff,-1000|rang,200|laststatus,0|lastreset,$today", job.description)
        verify(jobRepository, times(1)).saveAndFlush(job)
    }

    @Test
    fun `evaluateDualSensor calculates pea minus solar plus diff correctly with solar_ted deduction`() {
        val peaDevice = me.pixka.iot.d.Device(id = 1, ip = "192.168.1.10")
        val solarDevice = me.pixka.iot.d.Device(id = 2, ip = "192.168.1.11")
        val peaSensor = me.pixka.iot.d.JobSensor(id = 10, name = "PEA", device = peaDevice)
        val solarSensor = me.pixka.iot.d.JobSensor(id = 11, name = "Solar", device = solarDevice)

        // pea_e = 500
        `when`(deviceSolarReader.readFieldValue(peaDevice, "/", "e")).thenReturn(Pair(BigDecimal("500"), null))
        // solar_e = 300, solar_ted = 50 -> real_pea = 500 - 50 = 450
        `when`(deviceSolarReader.readFields(solarDevice, "/", "e", "ted")).thenReturn(
            Pair(mapOf("e" to BigDecimal("300"), "ted" to BigDecimal("50")), null)
        )

        val job = Job(id = 1L, description = "diff,50|rang,200")

        val result = service.evaluateDualSensor(job, listOf(peaSensor, solarSensor))

        // real_pea = 450, pea-solar = 450 - 300 = 150, total_result = 150 + 50 = 200, rang = 200 (canRun false since 200 is not > 200)
        assertFalse(result.canRun)
        assertEquals(BigDecimal("200"), result.statusValue)
        assertEquals(BigDecimal("50"), result.diff)
        assertEquals(BigDecimal("200"), result.hlow)
        assertTrue(result.status!!.contains("pea_e=500"))
        assertTrue(result.status!!.contains("solar_ted=50"))
        assertTrue(result.status!!.contains("real_pea=450"))
        assertTrue(result.status!!.contains("solar_e=300"))
        assertTrue(result.status!!.contains("pea-solar=150"))
        assertTrue(result.status!!.contains("diff=50"))
        assertTrue(result.status!!.contains("status=200"))
    }

    @Test
    fun `evaluateDualSensor resets solar_ted baseline on resetday`() {
        val today = java.time.LocalDate.now()
        val peaDevice = me.pixka.iot.d.Device(id = 1, ip = "192.168.1.10")
        val solarDevice = me.pixka.iot.d.Device(id = 2, ip = "192.168.1.11")
        val peaSensor = me.pixka.iot.d.JobSensor(id = 10, name = "PEA", device = peaDevice)
        val solarSensor = me.pixka.iot.d.JobSensor(id = 11, name = "Solar", device = solarDevice)

        `when`(deviceSolarReader.readFieldValue(peaDevice, "/", "e")).thenReturn(Pair(BigDecimal("600"), null))
        // solar_e = 300, solar_ted = 100
        `when`(deviceSolarReader.readFields(solarDevice, "/", "e", "ted")).thenReturn(
            Pair(mapOf("e" to BigDecimal("300"), "ted" to BigDecimal("100")), null)
        )

        val job = Job(id = 1L, description = "resetday,22|diff,0|rang,200")

        val result = service.evaluateDualSensor(job, listOf(peaSensor, solarSensor), dayOfMonth = 22)

        // On resetday, lastted is set to current solar_ted (100).
        // effective_solar_ted = 100 - 100 = 0.
        // real_pea = 600 - 0 = 600.
        // pea-solar = 600 - 300 = 300.
        // statusValue = 300 + 0 = 300.
        assertTrue(result.canRun)
        assertEquals(BigDecimal("300"), result.statusValue)
        assertEquals("resetday,22|diff,0|rang,200|lastted,100|lastreset,$today|laststatus,300", job.description)
        verify(jobRepository, times(2)).saveAndFlush(job)
    }
}
