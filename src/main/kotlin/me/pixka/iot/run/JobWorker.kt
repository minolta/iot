package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobSensor
import me.pixka.iot.o.SensorReadResult
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceSensorReader
import me.pixka.iot.s.DeviceService
import org.slf4j.LoggerFactory
import java.util.Date

class JobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val sensors: List<JobSensor> = emptyList(),
    private val portRunner: DevicePortRunner? = null,
    private val sensorReader: DeviceSensorReader? = null,
    private val deviceService: DeviceService? = null,
    private val portStatusReader: DevicePortStatusReader? = null,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private val sensorResults = mutableListOf<SensorReadResult>()

    private var isWaiting = false

    override fun getJobId(): Long = job.id

    override fun getJob(): Job = job

    override fun runStatus(): Boolean = running && !isWaiting

    override fun setRun(running: Boolean) {
        this.running = running
    }

    override fun state(): String? = currentState

    override fun startRun(): Date? = startTime

    fun sensorReadResults(): List<SensorReadResult> = sensorResults.toList()

    override fun run() {
        running = true
        isWaiting = false
        startTime = Date()
        try {
            currentState = "started"
            logger.info("Running job id=${job.id} name=${job.name} type=${job.jobtype?.name}")

            val enabledSensors = sensors.filter { it.enable != false }
            if (deviceService != null && !PortConditionSupport.checkJobPortConditions(job, enabledSensors, deviceService, portStatusReader, null, { currentState = it })) {
                isWaiting = true
                finishAndExit("notrun")
                logger.info("Job id=${job.id} finished - port conditions not matched")
                return
            }

            val dataSensors = enabledSensors.filter { !PortConditionSupport.isConditionSensor(it) }
            if (dataSensors.isNotEmpty()) {
                readSensorTargets(dataSensors)
            }

            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPorts.isNotEmpty()) {
                runPortTargets(enabledPorts)
            }

            finishAndExit("completed")
            logger.info("Completed job id=${job.id} name=${job.name}")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            logger.warn("Job id=${job.id} interrupted")
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            logger.error("Job id=${job.id} failed: ${e.message}")
        } finally {
            running = false
        }
    }

    private fun isActive(): Boolean = running && !Thread.currentThread().isInterrupted

    private fun finishAndExit(state: String) {
        JobWorkerSupport.finishCycle(job, { currentState = it }, { isWaiting = true }) { isActive() }
        if (isActive()) {
            currentState = state
        }
    }

    private fun readSensorTargets(enabledSensors: List<JobSensor>) {
        enabledSensors.forEach { target ->
            if (!isActive()) return
            currentState = "read sensor ${target.name ?: target.device?.name ?: target.device_id}"
            if (sensorReader == null) {
                logger.warn("Job id=${job.id} has sensors but no sensor reader configured")
                return
            }

            val result = sensorReader.readSensor(target)
            sensorResults.add(result)
            if (result.success) {
                logger.info(
                    "Job id=${job.id} read sensor ${target.name ?: target.device?.name}: " +
                        "h=${result.h} t=${result.t} v=${result.v}",
                )
            } else {
                logger.warn(
                    "Job id=${job.id} failed reading sensor ${target.name ?: target.device?.name}: ${result.error}",
                )
            }
        }
    }

    private fun runPortTargets(enabledPorts: List<JobPort>) {
        JobPortSupport.runPorts(
            jobId = job.id,
            ports = enabledPorts,
            portRunner = portRunner,
            shouldContinue = { isActive() },
            onStateChange = { currentState = it }
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(JobWorker::class.java)
    }
}
