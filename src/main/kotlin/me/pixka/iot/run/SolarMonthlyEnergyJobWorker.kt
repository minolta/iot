package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobSensor
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DeviceService
import me.pixka.iot.s.DeviceSolarReader
import me.pixka.iot.s.SolarMonthlyEnergyService
import org.slf4j.LoggerFactory
import java.util.Date

class SolarMonthlyEnergyJobWorker(
    private val job: Job,
    private val sensors: List<JobSensor> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val deviceSolarReader: DeviceSolarReader,
    private val deviceService: DeviceService,
    private val solarMonthlyEnergyService: SolarMonthlyEnergyService,
) : JobRunInterface {

    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private var isWaiting = false

    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        logger.info("SolarMonthlyEnergy job id=${job.id} stopped - outside time range")
    }

    override fun getJobId(): Long = job.id

    override fun getJob(): Job = job

    override fun runStatus(): Boolean = running && !isWaiting

    override fun setRun(running: Boolean) {
        this.running = running
    }

    override fun state(): String? = currentState

    override fun startRun(): Date? = startTime

    override fun run() {
        running = true
        isWaiting = false
        startTime = Date()
        try {
            currentState = "started"
            logger.info("SolarMonthlyEnergy job id=${job.id} name=${job.name}")

            if (!checkTimeService.checkTime(job)) {
                currentState = "skipped: outside time range"
                logger.info("SolarMonthlyEnergy job id=${job.id} skipped - outside time range")
                return
            }

            val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id)
            if (device == null) {
                currentState = "error: job device missing"
                logger.error("SolarMonthlyEnergy job id=${job.id} failed - job device not configured")
                return
            }
            job.device = device

            val sensorPath = sensors.find { it.enable != false }?.readPath ?: "/"
            var (tdeValue, err) = deviceSolarReader.readFieldValue(device, sensorPath, "tde")
            if (tdeValue == null) {
                val (fallbackVal, fallbackErr) = deviceSolarReader.readFieldValue(device, sensorPath, "ted")
                tdeValue = fallbackVal
                if (err == null) err = fallbackErr
            }

            if (tdeValue == null) {
                currentState = "error: ${err ?: "Missing tde/ted value"}"
                logger.warn("SolarMonthlyEnergy job id=${job.id} failed reading tde: ${err ?: "Missing tde"}")
                return
            }

            val record = solarMonthlyEnergyService.recordEnergy(job, tdeValue)
            if (record != null) {
                currentState = "e=${record.e} m=${record.m} y=${record.y} tde=$tdeValue"
                logger.info(
                    "SolarMonthlyEnergy job id=${job.id} recorded e=${record.e} m=${record.m} y=${record.y} lastupdate=${record.lastupdate}",
                )
            } else {
                currentState = "error: failed to record energy"
            }

            finishCycle(currentState ?: "done")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            logger.warn("SolarMonthlyEnergy job id=${job.id} interrupted")
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            logger.error("SolarMonthlyEnergy job id=${job.id} failed: ${e.message}", e)
        } finally {
            running = false
        }
    }

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(
            job = job,
            onStateChange = { phase -> currentState = phase },
            onWaitStart = { isWaiting = true },
            shouldContinue = { activeCheck.isActive() },
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SolarMonthlyEnergyJobWorker::class.java)

        const val JOB_TYPE_NAME = "solarmonthlyenergy"
        const val JOB_TYPE_NAME_ALIAS = "solarmonth"
    }
}
