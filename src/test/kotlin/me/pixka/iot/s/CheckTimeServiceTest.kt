package me.pixka.iot.s

import me.pixka.iot.d.Job
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date

class CheckTimeServiceTest {

    private val service = CheckTimeService()

    @Test
    fun `hasScheduleConstraints when both daily times set`() {
        val job = Job(stimes = "6:00 AM", etimes = "6:00 PM")
        assertTrue(service.hasScheduleConstraints(job))
    }

    @Test
    fun `hasScheduleConstraints false when only start time set`() {
        val job = Job(stimes = "6:00 AM")
        assertFalse(service.hasScheduleConstraints(job))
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

    private fun atTime(time: LocalTime): Date =
        Date.from(LocalDate.now().atTime(time).atZone(ZoneId.systemDefault()).toInstant())
}
