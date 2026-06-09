package me.pixka.iot.s

import me.pixka.iot.config.ScheduleProperties
import me.pixka.iot.d.Job
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date

class CheckTimeServiceTest {

    private val service = CheckTimeService(ScheduleProperties())

    @Test
    fun `hasScheduleConstraints when both daily times set`() {
        val job = Job(stimes = "6:00 AM", etimes = "6:00 PM")
        assertTrue(service.hasScheduleConstraints(job))
    }

    @Test
    fun `hasScheduleConstraints when only start time set`() {
        val job = Job(stimes = "6:00 AM")
        assertTrue(service.hasScheduleConstraints(job))
    }

    @Test
    fun `hasScheduleConstraints when only end time set`() {
        val job = Job(etimes = "6:00 PM")
        assertTrue(service.hasScheduleConstraints(job))
    }

    @Test
    fun `shouldContinueDuringRun false outside daily window`() {
        val job = Job(stimes = "6:00", etimes = "18:00")
        assertFalse(service.shouldContinueDuringRun(job, atTime(LocalTime.of(18, 54))))
    }

    @Test
    fun `shouldContinueDuringRun true inside daily window`() {
        val job = Job(stimes = "6:00", etimes = "18:00")
        assertTrue(service.shouldContinueDuringRun(job, atTime(LocalTime.of(12, 0))))
    }

    @Test
    fun `shouldContinueDuringRun true when no schedule configured`() {
        val job = Job()
        assertTrue(service.shouldContinueDuringRun(job))
    }

    @Test
    fun `shouldContinueDuringRun false outside partial daily window with only end time`() {
        val job = Job(etimes = "18:00")
        assertFalse(service.shouldContinueDuringRun(job, atTime(LocalTime.of(18, 54))))
    }

    @Test
    fun `checkTime true inside daily window`() {
        val job = Job(stimes = "06:00", etimes = "20:00")
        assertTrue(service.checkTime(job, atTime(LocalTime.of(7, 7))))
    }

    @Test
    fun `checkTime false outside daily window`() {
        val job = Job(stimes = "20:00", etimes = "21:00")
        assertFalse(service.checkTime(job, atTime(LocalTime.of(7, 7))))
    }

    @Test
    fun `checkTime uses configured timezone for daily window`() {
        val bangkok = CheckTimeService(ScheduleProperties(timezone = "Asia/Bangkok"))
        val job = Job(stimes = "06:00", etimes = "20:00")
        val utcInstant = LocalDate.of(2026, 6, 7)
            .atTime(0, 30)
            .toInstant(ZoneOffset.UTC)
        val asDate = Date.from(utcInstant)

        assertTrue(bangkok.checkTime(job, asDate))
    }

    private fun atTime(time: LocalTime): Date =
        Date.from(LocalDate.now().atTime(time).atZone(ZoneId.systemDefault()).toInstant())
}
