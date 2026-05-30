package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobSensor
import me.pixka.iot.o.SensorReadResult
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DeviceSensorReader
import org.slf4j.LoggerFactory
import java.util.Date

class TempJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val sensors: List<JobSensor> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val portRunner: DevicePortRunner? = null,
    private val sensorReader: DeviceSensorReader? = null,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private val sensorResults = mutableListOf<SensorReadResult>()
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        logger.info("TempWork job id=${job.id} stopped - outside time range")
    }

    override fun getJobId(): Long = job.id

    override fun getJob(): Job = job

    override fun runStatus(): Boolean = running

    override fun setRun(running: Boolean) {
        this.running = running
    }

    override fun state(): String? = currentState

    override fun startRun(): Date? = startTime

    fun sensorReadResults(): List<SensorReadResult> = sensorResults.toList()

    override fun run() {
        running = true
        startTime = Date()
        try {
            currentState = "started"
            logger.info("TempWork job id=${job.id} name=${job.name}")

            if (!checkTimeService.checkTime(job)) {
                currentState = "skipped: outside time range"
                logger.info("TempWork job id=${job.id} skipped - outside time range")
                return
            }

            val enabledSensors = sensorTargets()
            if (enabledSensors.isEmpty()) {
                currentState = "skipped: no sensors"
                logger.warn("TempWork job id=${job.id} skipped - no enabled sensors")
                return
            }

            if (sensorReader == null) {
                currentState = "error: sensor reader missing"
                logger.error("TempWork job id=${job.id} failed - sensor reader not configured")
                return
            }

            val temperatureInRange = readTemperatureAndCheckRange(enabledSensors)
            if (!temperatureInRange) {
                finishCycle("completed: temperature out of range, ports skipped")
                logger.info(
                    "TempWork job id=${job.id} finished - temperature outside range " +
                        "tlow=${job.tlow} thigh=${job.thigh}, ports not run",
                )
                return
            }

            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPorts.isEmpty()) {
                finishCycle("completed: temperature in range, no ports")
                logger.info("TempWork job id=${job.id} temperature in range but no ports configured")
                return
            }

            currentState = "running ports"
            JobPortSupport.runPorts(job.id, enabledPorts, portRunner, { isActive() }) { currentState = it }
            finishCycle("completed: temperature in range, ports executed")
            logger.info("TempWork job id=${job.id} completed - ports executed")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            logger.warn("TempWork job id=${job.id} interrupted")
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            logger.error("TempWork job id=${job.id} failed: ${e.message}")
        } finally {
            running = false
        }
    }

    private fun isActive(): Boolean = activeCheck.isActive()

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(job, { currentState = it }) { isActive() }
        if (isActive()) {
            currentState = finalState
        }
    }

    private fun readTemperatureAndCheckRange(enabledSensors: List<JobSensor>): Boolean {
        var temperatureInRange = false

        enabledSensors.forEach { target ->
            if (!isActive()) return temperatureInRange
            currentState = "read temperature ${target.name ?: target.device?.name ?: target.device_id}"
            val result = sensorReader!!.readSensor(target)
            sensorResults.add(result)

            if (!result.success) {
                logger.warn(
                    "TempWork job id=${job.id} failed reading sensor " +
                        "${target.name ?: target.device?.name}: ${result.error}",
                )
                return@forEach
            }

            val temperature = result.t?.toDouble()
            if (temperature == null) {
                logger.warn(
                    "TempWork job id=${job.id} sensor ${target.name ?: target.device?.name} returned no temperature value",
                )
                return@forEach
            }

            logger.info(
                "TempWork job id=${job.id} sensor ${target.name ?: target.device?.name}: t=$temperature " +
                    "range=${job.tlow}-${job.thigh}",
            )

            if (isTemperatureInRange(temperature)) {
                temperatureInRange = true
            }
        }

        return temperatureInRange
    }

    private fun sensorTargets(): List<JobSensor> {
        val enabled = sensors.filter { it.enable != false }
        if (enabled.isNotEmpty()) {
            return enabled
        }

        val device = job.device ?: return emptyList()
        return listOf(
            JobSensor(
                device = device,
                device_id = device.id,
                name = device.name,
                sensorType = "humidity",
                readPath = "/",
            ),
        )
    }

    private fun isTemperatureInRange(temperature: Double): Boolean {
        val low = job.tlow?.toDouble()
        val high = job.thigh?.toDouble()
        if (low == null && high == null) {
            return true
        }
        if (low != null && temperature < low) {
            return false
        }
        if (high != null && temperature > high) {
            return false
        }
        return true
    }

    companion object {
        private val logger = LoggerFactory.getLogger(TempJobWorker::class.java)

        const val JOB_TYPE_NAME = "tempwork"
    }
}
