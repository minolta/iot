package me.pixka.iot.s

import me.pixka.iot.config.ScheduleProperties
import me.pixka.iot.d.Job
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Date
import java.util.Locale

@Service
class CheckTimeService(
    properties: ScheduleProperties,
) {
    private val zoneId: ZoneId = resolveZone(properties.timezone)

    fun checkTime(job: Job, now: Date = Date()): Boolean {
        job.sdate?.let { if (now.before(it)) return false }
        job.edate?.let { if (now.after(it)) return false }
        val localNow = now.toInstant().atZone(zoneId).toLocalTime()
        return checkDailyTime(job.stimes, job.etimes, localNow, job.name ?: "job-${job.id}")
    }

    /** True when the job has a daily window and/or calendar dates. */
    fun hasScheduleConstraints(job: Job): Boolean {
        val start = job.stimes?.trim()?.takeIf { it.isNotEmpty() }
        val end = job.etimes?.trim()?.takeIf { it.isNotEmpty() }
        return start != null || end != null || job.sdate != null || job.edate != null
    }

    /**
     * Re-check schedule while a worker is running (ports, runtime, waittime).
     * Jobs without stimes/etimes and without sdate/edate are unchanged.
     */
    fun shouldContinueDuringRun(job: Job, now: Date = Date()): Boolean {
        if (!hasScheduleConstraints(job)) {
            return true
        }
        return checkTime(job, now)
    }

    fun checkDailyTime(startTime: String?, endTime: String?, now: LocalTime = LocalTime.now(), jobName: String = ""): Boolean {
        val startRaw = startTime?.trim()?.takeIf { it.isNotEmpty() }
        val endRaw = endTime?.trim()?.takeIf { it.isNotEmpty() }

        if (startRaw == null && endRaw == null) {
            return true
        }

        val start = startRaw?.let { parseTime(it, jobName) ?: return false }
        val end = endRaw?.let { parseTime(it, jobName) ?: return false }

        return when {
            start != null && end != null -> isWithinRange(now, start, end)
            start != null -> !now.isBefore(start)
            else -> !now.isAfter(end!!)
        }
    }

    private fun isWithinRange(now: LocalTime, start: LocalTime, end: LocalTime): Boolean {
        return if (end.isAfter(start) || end == start) {
            !now.isBefore(start) && !now.isAfter(end)
        } else {
            // Overnight window, e.g. 22:00 - 06:00
            !now.isBefore(start) || !now.isAfter(end)
        }
    }

    private fun parseTime(value: String, jobName: String): LocalTime? {
        for (pattern in TIME_PATTERNS) {
            try {
                return LocalTime.parse(value.uppercase(Locale.US), DateTimeFormatter.ofPattern(pattern, Locale.US))
            } catch (_: DateTimeParseException) {
            }
        }
        logger.warn("Could not parse time '$value' for job $jobName")
        return null
    }

    companion object {
        private val logger = LoggerFactory.getLogger(CheckTimeService::class.java)

        fun resolveZone(timezone: String?): ZoneId {
            val id = timezone?.trim()?.takeIf { it.isNotEmpty() } ?: return ZoneId.systemDefault()
            return try {
                ZoneId.of(id)
            } catch (e: Exception) {
                logger.warn("Invalid iot.schedule.timezone '$id', using system default: ${e.message}")
                ZoneId.systemDefault()
            }
        }

        private val TIME_PATTERNS = listOf(
            "H:mm",
            "HH:mm",
            "H:mm:ss",
            "HH:mm:ss",
            "h:mm a",
            "hh:mm a",
            "h:mm:ss a",
            "hh:mm:ss a",
        )
    }
}
