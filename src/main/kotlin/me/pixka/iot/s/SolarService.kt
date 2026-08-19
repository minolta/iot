package me.pixka.iot.s

import me.pixka.iot.d.Job
import me.pixka.iot.o.SolarCheckResult
import me.pixka.iot.o.SolarReadingResult
import me.pixka.iot.o.SolarRunState
import me.pixka.iot.r.JobRepository
import me.pixka.iot.run.SolarConfigParser
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference

@Service
class SolarService(
    private val deviceSolarReader: DeviceSolarReader,
    private val readVDataService: ReadVDataService,
    private val jobRepository: JobRepository,
) {
    private val runState = AtomicReference(SolarRunState())

    fun canRunSolar(): Boolean = runState.get().canRun

    fun solarRunState(): SolarRunState = runState.get()

    fun statusLine(): String {
        val state = runState.get()
        if (!state.status.isNullOrBlank()) {
            return state.status!!
        }
        return buildString {
            append("solarCanRun=${state.canRun}")
            state.statusValue?.let { append(" status=${formatDecimal(it)}") }
            state.hlow?.let { append(" rang=${formatDecimal(it)}") }
        }.ifBlank { "solar: no check yet" }
    }

    fun checkAndNotify(job: Job): SolarCheckResult {
        val result = check(job)
        notifyWorkers(job.id, result)
        return result
    }

    fun check(job: Job): SolarCheckResult {
        val device = job.device
            ?: return SolarCheckResult(canRun = false, error = "Job device not configured")

        return evaluate(job, deviceSolarReader.readSolar(device))
    }

    fun evaluate(
        job: Job,
        reading: SolarReadingResult,
        dayOfMonth: Int = LocalDate.now().dayOfMonth
    ): SolarCheckResult {
        if (!reading.success) {
            return SolarCheckResult(
                canRun = false,
                reading = reading,
                error = reading.error ?: "Failed to read solar data",
            )
        }

        val diff = reading.diff()
            ?: return SolarCheckResult(
                canRun = false,
                reading = reading,
                error = "Missing epp or epn",
            )

        val diffOffset = resolveDiffOffset(job)
        val hlow = resolveHlow(job)
            ?: return SolarCheckResult(
                canRun = false,
                diff = diff,
                reading = reading,
                error = "Solar rang is required in description (diff,-590|rang,200) or job.hlow",
            )

        var finalDiffOffset = diffOffset
        var statusValue = diff.add(diffOffset)

        val resetDay = SolarConfigParser.parseResetDay(job.description)
        if (resetDay != null && resetDay == dayOfMonth) {
            val today = LocalDate.now()
            val lastReset = SolarConfigParser.parseLastReset(job.description)
            val alreadyResetToday = lastReset != null && (lastReset == today || lastReset.isAfter(today.minusDays(1)))

            if (!alreadyResetToday) {
                val newDiffOffset = if (diffOffset < BigDecimal.ZERO) {
                    diffOffset.subtract(statusValue)
                } else {
                    diffOffset.add(statusValue)
                }
                var newDesc = SolarConfigParser.updateDiffOffset(job.description ?: "", newDiffOffset)
                newDesc = SolarConfigParser.updateLastStatus(newDesc, statusValue)
                newDesc = SolarConfigParser.updateLastReset(newDesc, today)
                if (newDesc != job.description) {
                    job.description = newDesc
                    jobRepository.saveAndFlush(job)
                }
                finalDiffOffset = newDiffOffset
                statusValue = diff.add(newDiffOffset)
            }
        }

        val canRun = statusValue.compareTo(hlow) > 0
        val readVStatus = readVDataService.formatForStatus(readVDataService.latestReadingsForSolar(job))
        val status = formatStatus(reading, diff, finalDiffOffset, hlow, statusValue, canRun, readVStatus)

        return SolarCheckResult(
            canRun = canRun,
            status = status,
            diff = diff,
            statusValue = statusValue,
            hlow = hlow,
            reading = reading,
        )
    }

    private fun notifyWorkers(checkJobId: Long, result: SolarCheckResult) {
        val canRun = result.canRun && result.error == null
        val state = SolarRunState(
            canRun = canRun,
            status = result.status ?: result.error,
            statusValue = result.statusValue,
            hlow = result.hlow,
            checkJobId = checkJobId,
        )
        runState.set(state)
        logger.info(
            "Solar notify checkJobId=$checkJobId canRun=$canRun " +
                "statusValue=${result.statusValue} hlow=${result.hlow}",
        )
    }

    private fun formatStatus(
        reading: SolarReadingResult,
        diff: BigDecimal,
        diffOffset: BigDecimal,
        hlow: BigDecimal,
        statusValue: BigDecimal,
        canRun: Boolean,
        readVStatus: String? = null,
    ): String {
        val parts = mutableListOf(
            "epp=${formatDecimal(reading.epp!!)}",
            "epn=${formatDecimal(reading.epn!!)}",
        )
        reading.ia?.let { parts.add("ia=${formatDecimal(it)}") }
        reading.ua?.let { parts.add("ua=${formatDecimal(it)}") }
        readVStatus?.let { parts.add(it) }
        parts.add("epp-epn=${formatDecimal(diff)}")
        parts.add("diff=${formatDecimal(diffOffset)}")
        parts.add("status=${formatDecimal(statusValue)}")
        parts.add("rang=${formatDecimal(hlow)}")
        parts.add("canRun=$canRun")
        return parts.joinToString(" ")
    }

    private fun formatDecimal(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()

    private fun resolveDiffOffset(job: Job): BigDecimal =
        SolarConfigParser.parseDiffOffset(job.description) ?: job.tlow ?: BigDecimal.ZERO

    private fun resolveHlow(job: Job): BigDecimal? =
        SolarConfigParser.parseHlow(job.description) ?: job.hlow

    companion object {
        private val logger = LoggerFactory.getLogger(SolarService::class.java)
    }
}

