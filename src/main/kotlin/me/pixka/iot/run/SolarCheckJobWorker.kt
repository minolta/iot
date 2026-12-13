package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobSensor
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DeviceService
import me.pixka.iot.s.SolarService
import org.slf4j.LoggerFactory
import java.util.Date

class SolarCheckJobWorker(
    private val job: Job,
    private val sensors: List<JobSensor> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val solarService: SolarService,
    private val deviceService: DeviceService,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        logger.info("SolarCheck job id=${job.id} stopped - outside time range")
    }

    private var isWaiting = false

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
            logger.info("SolarCheck job id=${job.id} name=${job.name}")

            if (!checkTimeService.checkTime(job)) {
                currentState = "skipped: outside time range"
                logger.info("SolarCheck job id=${job.id} skipped - outside time range")
                return
            }

            val enabledSensors = sensors.filter { it.enable != false }
            enabledSensors.forEach { sensor ->
                if (sensor.device == null && sensor.device_id != null) {
                    sensor.device = deviceService.find(sensor.device_id!!)
                }
            }

            val isDualSensorMode = enabledSensors.size >= 2 ||
                JobTypeNames.matches(job.jobtype?.name, JOB_TYPE_NAME_2, "solarcheck2sensor")

            val solarCheck = if (isDualSensorMode) {
                currentState = "read dual solar sensors (solar/pea) job#${job.id}"
                logger.info("SolarCheck job id=${job.id} reading dual sensors (solar & pea)")
                solarService.checkAndNotifyDualSensor(job, sensors)
            } else {
                val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id)
                if (device == null) {
                    currentState = "error: job device missing"
                    logger.error("SolarCheck job id=${job.id} failed - job device not configured")
                    return
                }
                job.device = device
                currentState = "read solar ${device.name ?: device.mac} dev#${device.id} ip=${device.ip}"
                logger.info(
                    "SolarCheck job id=${job.id} reading solar dev#${device.id} ip=${device.ip} url=http://${device.ip}/",
                )
                solarService.checkAndNotify(job)
            }

            if (solarCheck.error != null && solarCheck.reading?.success != true && !isDualSensorMode) {
                currentState = "error: ${solarCheck.error}"
                logger.warn("SolarCheck job id=${job.id} failed: ${solarCheck.error}")
                return
            } else if (solarCheck.error != null && isDualSensorMode) {
                currentState = "error: ${solarCheck.error}"
                logger.warn("SolarCheck job id=${job.id} failed: ${solarCheck.error}")
                return
            }

            currentState = solarCheck.status
            logger.info("SolarCheck job id=${job.id} ${solarCheck.status}")

            val notifyState = if (solarCheck.canRun) {
                "notified: solar workers can run"
            } else {
                "notified: solar workers cannot run"
            }
            finishCycle(notifyState)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            logger.warn("SolarCheck job id=${job.id} interrupted")
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            logger.error("SolarCheck job id=${job.id} failed: ${e.message}")
        } finally {
            running = false
        }
    }

    private fun isActive(): Boolean = activeCheck.isActive()

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(
            job = job,
            onStateChange = { phase ->
                currentState = solarService.solarRunState().status?.let { "$it | $phase" } ?: phase
            },
            onWaitStart = { isWaiting = true },
            shouldContinue = { isActive() }
        )
        if (isActive()) {
            currentState = solarService.solarRunState().status?.let { "$it | $finalState" } ?: finalState
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SolarCheckJobWorker::class.java)

        const val JOB_TYPE_NAME = "solarcheck"
        const val JOB_TYPE_NAME_2 = "solarcheck2"
    }
}
