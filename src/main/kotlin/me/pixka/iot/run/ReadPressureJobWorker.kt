package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobSensor
import me.pixka.iot.o.SensorReadResult
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceSensorReader
import me.pixka.iot.s.DeviceService
import org.slf4j.LoggerFactory
import java.util.Date

class ReadPressureJobWorker(
    private val job: Job,
    private val sensors: List<JobSensor> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val sensorReader: DeviceSensorReader?,
    private val deviceService: DeviceService? = null,
    private val portStatusReader: DevicePortStatusReader? = null,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private var readSummary: String? = null
    private val sensorResults = mutableListOf<SensorReadResult>()
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        logger.info("ReadPressure job id=${job.id} stopped - outside time range")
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

    fun sensorReadResults(): List<SensorReadResult> = sensorResults.toList()

    override fun run() {
        running = true
        isWaiting = false
        startTime = Date()
        try {
            currentState = "started"
            logger.info("ReadPressure job id=${job.id} name=${job.name}")

            if (!checkTimeService.checkTime(job)) {
                currentState = "skipped: outside time range"
                logger.info("ReadPressure job id=${job.id} skipped - outside time range")
                return
            }

            val targets = sensorTargets()
            if (targets.isEmpty()) {
                currentState = "skipped: no device"
                logger.warn("ReadPressure job id=${job.id} skipped - no sensors or device configured")
                return
            }

            if (deviceService != null && !PortConditionSupport.checkJobPortConditions(job, targets, deviceService, portStatusReader, null, { setState(it) })) {
                isWaiting = true
                JobWorkerSupport.finishCycle(job, { setState(it) }, { isWaiting = true }) { isActive() }
                logger.info("ReadPressure job id=${job.id} finished - port conditions not matched")
                return
            }

            if (sensorReader == null) {
                currentState = "error: sensor reader missing"
                logger.error("ReadPressure job id=${job.id} failed - sensor reader not configured")
                return
            }

            val dataSensors = targets.filter { !PortConditionSupport.isConditionSensor(it) }
            if (dataSensors.isNotEmpty()) {
                readAndSavePressure(dataSensors)
            }
            JobWorkerSupport.finishCycle(job, { setState(it) }, { isWaiting = true }) { isActive() }
            if (isActive()) {
                setState("ready")
            }
            logger.info("ReadPressure job id=${job.id} cycle finished, ready to run again")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            logger.warn("ReadPressure job id=${job.id} interrupted")
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            logger.error("ReadPressure job id=${job.id} failed: ${e.message}")
        } finally {
            running = false
        }
    }

    private fun isActive(): Boolean = activeCheck.isActive()

    private fun setState(phase: String) {
        currentState = readSummary?.let { "$it | $phase" } ?: phase
    }

    private fun readAndSavePressure(targets: List<JobSensor>) {
        val summaries = mutableListOf<String>()
        targets.forEach { target ->
            if (!isActive()) return
            val label = target.name ?: target.device?.name ?: target.device_id?.toString() ?: "sensor"
            setState("read pressure $label")
            val result = sensorReader!!.readSensor(target)
            sensorResults.add(result)

            if (result.success) {
                summaries.add(formatReadResult(label, result))
                logger.info(
                    "ReadPressure job id=${job.id} saved pressure from $label: psi=${result.psi}",
                )
            } else {
                logger.warn(
                    "ReadPressure job id=${job.id} failed reading $label: ${result.error}",
                )
            }
        }
        if (summaries.isNotEmpty()) {
            readSummary = summaries.joinToString(" ")
            currentState = readSummary
        }
    }

    private fun formatReadResult(label: String, result: SensorReadResult): String {
        val psi = result.psi?.stripTrailingZeros()?.toPlainString() ?: "—"
        return "$label: psi=$psi"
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
                sensorType = "pressure",
                readPath = "/",
            ),
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ReadPressureJobWorker::class.java)

        const val JOB_TYPE_NAME = "readpressure"

        val JOB_TYPE_NAMES = setOf("readpressure", "pressure")
    }
}
