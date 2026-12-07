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
    private val configService: SystemConfigService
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

    fun checkAndNotifyDualSensor(job: Job, sensors: List<me.pixka.iot.d.JobSensor>): SolarCheckResult {
        val result = evaluateDualSensor(job, sensors)
        notifyWorkers(job.id, result)
        return result
    }

    fun evaluateDualSensor(
        job: Job,
        sensors: List<me.pixka.iot.d.JobSensor>,
        dayOfMonth: Int = LocalDate.now().dayOfMonth
    ): SolarCheckResult {
        val enabledSensors = sensors.filter { it.enable != false }
        var solarSensor = enabledSensors.find { it.name?.trim()?.lowercase()?.contains("solar") == true }
        var peaSensor = enabledSensors.find { it.name?.trim()?.lowercase()?.contains("pea") == true }

        if (solarSensor == null || peaSensor == null) {
            if (enabledSensors.size >= 2) {
                solarSensor = solarSensor ?: enabledSensors[0]
                peaSensor = peaSensor ?: enabledSensors[1]
            } else {
                return SolarCheckResult(
                    canRun = false,
                    error = "Dual sensor solar check requires 2 sensors (labeled 'solar' and 'pea')",
                )
            }
        }

        val solarDevice = solarSensor.device ?: job.device
        val peaDevice = peaSensor.device ?: job.device

        if (solarDevice == null || peaDevice == null) {
            return SolarCheckResult(
                canRun = false,
                error = "Missing device for solar/pea sensors",
            )
        }

        val (peaE, peaError) = deviceSolarReader.readFieldValue(peaDevice, peaSensor.readPath ?: "/", "e")
        if (peaError != null || peaE == null) {
            return SolarCheckResult(
                canRun = false,
                error = peaError ?: "Failed reading 'e' from PEA sensor",
            )
        }

        val (solarFields, solarError) = deviceSolarReader.readFields(solarDevice, solarSensor.readPath ?: "/", "e", "ted")
        if (solarError != null || solarFields == null || solarFields["e"] == null) {
            return SolarCheckResult(
                canRun = false,
                error = solarError ?: "Failed reading 'e' from Solar sensor",
            )
        }
        val solarE = solarFields["e"]!!
        val solarTed = solarFields["ted"] ?: BigDecimal.ZERO

        var lastTed = SolarConfigParser.parseLastTed(job.description) ?: BigDecimal.ZERO
        val resetDay = SolarConfigParser.parseResetDay(job.description)

        if (resetDay != null && resetDay == dayOfMonth) {

            //ตรวจสอบว่าวันนี้ตรงกับ reset day ยังถ้าตรง
            //TODO ตรวจสอบว่าเดือนนี้ มี 31 วันหรือไม่ถ้ามี update range 50+30  ถ้าไม่ใช่ 50+40
            val today = LocalDate.now()

            val lastReset = SolarConfigParser.parseLastReset(job.description)
            val alreadyResetToday = lastReset != null && (lastReset == today || lastReset.isAfter(today.minusDays(1)))

            if (!alreadyResetToday) {

                //ถ้าวกำหนดวัน reset
                lastTed = solarTed
                var newDesc = SolarConfigParser.updateLastTed(job.description ?: "", lastTed)
                newDesc = SolarConfigParser.updateLastReset(newDesc, today)

                //50 is base update range ด้วยเปลียนไปตามเดือน
                newDesc = SolarConfigParser.updateRangeValue(newDesc, getDaysOfmounth()+configService.getInt("baseunit",50))
                if (newDesc != job.description) {
                    job.description = newDesc
                    jobRepository.saveAndFlush(job)
                }


            }


        }

        val effectiveSolarTed = solarTed.subtract(lastTed).coerceAtLeast(BigDecimal.ZERO)
        val realPea = peaE.subtract(effectiveSolarTed)

        val result = realPea.subtract(solarE)
        val diffOffset = resolveDiffOffset(job)
        val statusValue = result.add(diffOffset)
        val hlow = resolveHlow(job) ?: BigDecimal.ZERO

        if (resetDay != null && resetDay == dayOfMonth) {
            val updatedDesc = SolarConfigParser.updateLastStatus(job.description ?: "", statusValue)
            if (updatedDesc != job.description) {
                job.description = updatedDesc
                jobRepository.saveAndFlush(job)
            }
        }

        val canRun = statusValue.compareTo(hlow) > 0
        val readVStatus = readVDataService.formatForStatus(readVDataService.latestReadingsForSolar(job))

        val parts = mutableListOf<String>()
        parts.add("pea_e=${formatDecimal(peaE)}")
        if (solarTed.compareTo(BigDecimal.ZERO) != 0) {
            parts.add("solar_ted=${formatDecimal(solarTed)}")
            if (lastTed.compareTo(BigDecimal.ZERO) != 0) {
                parts.add("lastted=${formatDecimal(lastTed)}")
            }
            parts.add("real_pea=${formatDecimal(realPea)}")
        }
        parts.add("solar_e=${formatDecimal(solarE)}")
        parts.add("pea-solar=${formatDecimal(result)}")
        parts.add("diff=${formatDecimal(diffOffset)}")
        parts.add("status=${formatDecimal(statusValue)}")
        parts.add("rang=${formatDecimal(hlow)}")
        parts.add("canRun=$canRun")
        readVStatus?.let { parts.add(it) }
        val statusStr = parts.joinToString(" ")

        return SolarCheckResult(
            canRun = canRun,
            status = statusStr,
            diff = diffOffset,
            statusValue = statusValue,
            hlow = hlow,
        )
    }

    private fun getDaysOfmounth(): Int {
        val days = LocalDate.now().dayOfMonth

        if (days == 31) {

            return configService.getInt("days31",15)

        }

        return configService.getInt("daysnot31",30)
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

