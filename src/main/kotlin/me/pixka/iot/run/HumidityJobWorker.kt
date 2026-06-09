package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobPump
import me.pixka.iot.d.JobSensor
import me.pixka.iot.o.SensorReadResult
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DeviceSensorReader
import me.pixka.iot.s.DeviceService
import org.slf4j.LoggerFactory
import java.util.Date

class HumidityJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val pumps: List<JobPump> = emptyList(),
    private val sensors: List<JobSensor> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val deviceService: DeviceService,
    private val portRunner: DevicePortRunner? = null,
    private val sensorReader: DeviceSensorReader? = null,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private val sensorResults = mutableListOf<SensorReadResult>()
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        logger.info("Humidity job id=${job.id} stopped - outside time range")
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
            logger.info("Humidity job id=${job.id} name=${job.name}")

            if (!checkTimeService.checkTime(job)) {
                currentState = "skipped: outside time range"
                logger.info("Humidity job id=${job.id} skipped - outside time range")
                return
            }

            val enabledSensors = sensors.filter { it.enable != false }
            if (enabledSensors.isEmpty()) {
                currentState = "skipped: no sensors"
                logger.warn("Humidity job id=${job.id} skipped - no enabled sensors")
                return
            }

            if (sensorReader == null) {
                currentState = "error: sensor reader missing"
                logger.error("Humidity job id=${job.id} failed - sensor reader not configured")
                return
            }

            val humidityInRange = readHumidityAndCheckRange(enabledSensors)
            if (!humidityInRange) {
                finishCycle("completed: humidity out of range, pump skipped")
                logger.info(
                    "Humidity job id=${job.id} finished - humidity outside range " +
                        "hlow=${job.hlow} hhigh=${job.hhigh}, pump not run",
                )
                return
            }

            val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id)
            if (device == null) {
                finishCycle("error: job device missing")
                logger.error("Humidity job id=${job.id} failed - job device not configured")
                return
            }
            job.device = device

            val enabledPumps = resolveEnabledPumps()
            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPumps.isEmpty() && enabledPorts.isEmpty()) {
                finishCycle("completed: humidity in range, no pumps or ports configured")
                logger.info("Humidity job id=${job.id} humidity in range but no pumps or ports configured")
                return
            }

            val pumpSimultaneous = JobPumpTimingSupport.isSimultaneousPumpMode(job.description, enabledPumps)
            val portSimultaneous = PortJobModeParser.isSimultaneousPorts(job.description)

            if (enabledPumps.isNotEmpty()) {
                enabledPumps.forEach { pump ->
                    JobDeviceResolver.resolve(deviceService, pump.device, pump.device_id)?.let { target ->
                        pump.device = target
                        pump.device_id = target.id
                    }
                }
                currentState = if (pumpSimultaneous) "running pumps (multi)" else "running pumps"
                if (pumpSimultaneous) {
                    logger.info(
                        "Humidity job id=${job.id} simultaneous pump mode - fire all pumps, " +
                            "gpioPerPortRuntime=${!portSimultaneous}",
                    )
                }
                JobPumpSupport.runPumps(
                    jobId = job.id,
                    pumps = enabledPumps,
                    portRunner = portRunner,
                    shouldContinue = { isActive() },
                    simultaneous = pumpSimultaneous,
                    onStateChange = { currentState = it },
                )
            }

            if (enabledPorts.isNotEmpty()) {
                enabledPorts.forEach { port ->
                    JobDeviceResolver.resolve(deviceService, port.device, port.device_id)?.let { target ->
                        port.device = target
                        port.device_id = target.id
                    }
                }
                currentState = if (portSimultaneous) "running ports (multi)" else "running ports"
                if (portSimultaneous) {
                    logger.info(
                        "Humidity job id=${job.id} simultaneous GPIO mode - fire all ports, " +
                            "job runtime=${job.runtime ?: 0}s waittime=${job.waittime ?: 0}s",
                    )
                }
                JobPortSupport.runPorts(
                    jobId = job.id,
                    ports = enabledPorts,
                    portRunner = portRunner,
                    shouldContinue = { isActive() },
                    waitLocally = !portSimultaneous,
                    usePortDeviceTiming = !portSimultaneous,
                    onStateChange = { currentState = it },
                )
            }

            finishCycle("completed: humidity in range, pumps executed")
            logger.info("Humidity job id=${job.id} completed - pumps/ports executed")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            logger.warn("Humidity job id=${job.id} interrupted")
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            logger.error("Humidity job id=${job.id} failed: ${e.message}")
        } finally {
            running = false
        }
    }

    private fun resolveEnabledPumps(): List<JobPump> {
        val configured = (pumps.ifEmpty { job.pumps.orEmpty() }).filter { it.enable != false }
        if (configured.isNotEmpty()) {
            return configured
        }
        val legacyDelay = job.pump ?: return emptyList()
        val device = job.device ?: return emptyList()
        return listOf(
            JobPump(
                device = device,
                device_id = device.id,
                port = LEGACY_PUMP_PORT_KEY,
                value = 1,
                runtime = legacyDelay,
                enable = true,
            ),
        )
    }

    private fun isActive(): Boolean = activeCheck.isActive()

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(job, { currentState = it }) { isActive() }
        if (isActive()) {
            currentState = finalState
        }
    }

    private fun readHumidityAndCheckRange(enabledSensors: List<JobSensor>): Boolean {
        var humidityInRange = false

        enabledSensors.forEach { target ->
            if (!isActive()) return humidityInRange
            currentState = "read humidity ${target.name ?: target.device?.name ?: target.device_id}"
            val result = sensorReader!!.readSensor(target)
            sensorResults.add(result)

            if (!result.success) {
                logger.warn(
                    "Humidity job id=${job.id} failed reading sensor " +
                        "${target.name ?: target.device?.name}: ${result.error}",
                )
                return@forEach
            }

            val humidity = result.h?.toDouble()
            if (humidity == null) {
                logger.warn(
                    "Humidity job id=${job.id} sensor ${target.name ?: target.device?.name} returned no humidity value",
                )
                return@forEach
            }

            logger.info(
                "Humidity job id=${job.id} sensor ${target.name ?: target.device?.name}: h=$humidity " +
                    "range=${job.hlow}-${job.hhigh}",
            )

            if (isHumidityInRange(humidity)) {
                humidityInRange = true
            }
        }

        return humidityInRange
    }

    private fun isHumidityInRange(humidity: Double): Boolean {
        val low = job.hlow?.toDouble()
        val high = job.hhigh?.toDouble()
        if (low == null && high == null) {
            return true
        }
        if (low != null && humidity < low) {
            return false
        }
        if (high != null && humidity > high) {
            return false
        }
        return true
    }

    companion object {
        private val logger = LoggerFactory.getLogger(HumidityJobWorker::class.java)

        const val LEGACY_PUMP_PORT_KEY = "d5"

        val JOB_TYPE_NAMES = setOf("humidity", "runhbyd1", "readhumidity")
    }
}
