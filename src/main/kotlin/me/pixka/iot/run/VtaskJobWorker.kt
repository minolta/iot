package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobSensor
import me.pixka.iot.o.SensorReadResult
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceSensorReader
import me.pixka.iot.s.DeviceService
import me.pixka.iot.s.JobLogService
import org.slf4j.LoggerFactory
import java.util.Date

class VtaskJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val sensors: List<JobSensor> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val jobLogService: JobLogService,
    private val deviceService: DeviceService,
    private val portRunner: DevicePortRunner? = null,
    private val sensorReader: DeviceSensorReader? = null,
    private val portStatusReader: DevicePortStatusReader? = null,
) : JobRunInterface {

    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private val sensorResults = mutableListOf<SensorReadResult>()
    private val jobLog = JobRunLogger(job, jobLogService, logger)
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        jobLog.info("Vtask job id=${job.id} stopped - outside time range", currentState)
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
            jobLog.info("Vtask job id=${job.id} name=${job.name}", currentState)

            if (!checkTimeService.checkTime(job)) {
                currentState = "skipped: outside time range"
                jobLog.info("Vtask job id=${job.id} skipped - outside time range", currentState)
                return
            }

            val enabledSensors = sensorTargets()
            if (enabledSensors.isEmpty()) {
                currentState = "skipped: no sensors"
                jobLog.warn("Vtask job id=${job.id} skipped - no enabled sensors", currentState)
                return
            }

            if (!PortConditionSupport.checkJobPortConditions(job, enabledSensors, deviceService, portStatusReader, jobLog, { currentState = it })) {
                isWaiting = true
                finishCycle("notrun")
                jobLog.info("Vtask job id=${job.id} finished - port conditions not matched, ports not run", currentState)
                return
            }

            if (sensorReader == null) {
                currentState = "error: sensor reader missing"
                jobLog.error("Vtask job id=${job.id} failed - sensor reader not configured", currentState)
                return
            }

            val voltSensors = enabledSensors.filter { !PortConditionSupport.isConditionSensor(it) }
            val dataSensors = voltSensors.ifEmpty {
                JobDeviceResolver.resolve(deviceService, job.device, job.device_id)?.let { device ->
                    listOf(JobSensor(device = device, device_id = device.id, name = device.name, sensorType = "volt", readPath = "/"))
                } ?: emptyList()
            }
            if (dataSensors.isEmpty()) {
                currentState = "skipped: no voltage sensors"
                jobLog.warn("Vtask job id=${job.id} skipped - no voltage sensors", currentState)
                return
            }

            val voltageInRange = readVoltageAndCheckRange(dataSensors)
            if (!voltageInRange) {
                isWaiting = true
                finishCycle("notrun")
                jobLog.info(
                    "Vtask job id=${job.id} finished - voltage outside range " +
                        "vlow=${job.vlow} vhigh=${job.vhigh}, ports not run",
                    currentState,
                )
                return
            }

            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPorts.isEmpty()) {
                finishCycle("completed: voltage in range, no ports")
                jobLog.info("Vtask job id=${job.id} voltage in range but no ports configured", currentState)
                return
            }

            val jobDevice = JobDeviceResolver.resolve(deviceService, job.device, job.device_id)
            if (jobDevice == null) {
                finishCycle("error: job device missing")
                jobLog.error("Vtask job id=${job.id} failed - job device not configured", currentState)
                return
            }
            job.device = jobDevice
            job.device_id = jobDevice.id

            enabledPorts.forEach { port ->
                JobDeviceResolver.resolve(deviceService, port.device, port.device_id)?.let { target ->
                    port.device = target
                    port.device_id = target.id
                }
                if (port.device == null) {
                    port.device = jobDevice
                    port.device_id = jobDevice.id
                }
            }

            val portSimultaneous = PortJobModeParser.isSimultaneousPorts(job.description)
            currentState = if (portSimultaneous) "running ports (multi)" else "running ports"
            if (portSimultaneous) {
                jobLog.info(
                    "Vtask job id=${job.id} simultaneous GPIO mode - fire all ports, " +
                        "job runtime=${job.runtime ?: 0}s waittime=${job.waittime ?: 0}s",
                    currentState,
                )
            }
            jobLog.info(
                "Vtask job id=${job.id} calling ${enabledPorts.size} GPIO target(s) " +
                    "simultaneous=$portSimultaneous",
                currentState,
            )
            enabledPorts.forEach { port -> logGpioTarget(port, portSimultaneous) }

            JobPortSupport.runPorts(
                jobId = job.id,
                ports = enabledPorts,
                portRunner = portRunner,
                shouldContinue = { isActive() },
                waitLocally = !portSimultaneous,
                usePortDeviceTiming = true,
                simultaneous = portSimultaneous,
                fallbackRuntime = job.runtime,
                onStateChange = { phase ->
                    currentState = phase
                    jobLog.info("Vtask job id=${job.id} GPIO $phase", phase)
                },
            )

            finishCycle("completed: voltage in range, ports executed")
            jobLog.info("Vtask job id=${job.id} completed - ports executed", currentState)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            jobLog.warn("Vtask job id=${job.id} interrupted", currentState)
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            jobLog.error("Vtask job id=${job.id} failed: ${e.message}", currentState)
        } finally {
            running = false
        }
    }

    private fun isActive(): Boolean = activeCheck.isActive()

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(
            job = job,
            onStateChange = { phase ->
                currentState = phase
                jobLog.info("Vtask job id=${job.id} $phase", phase)
            },
            onWaitStart = { isWaiting = true },
            shouldContinue = { isActive() }
        )
        if (isActive()) {
            currentState = finalState
        }
    }

    private fun readVoltageAndCheckRange(enabledSensors: List<JobSensor>): Boolean {
        var voltageInRange = false

        enabledSensors.forEach { target ->
            if (!isActive()) return voltageInRange
            val label = sensorLabel(target)
            val url = sensorUrl(target)
            currentState = "read voltage $label ip=${target.device?.ip ?: "?"}"
            jobLog.info(
                "Vtask job id=${job.id} calling sensor $label dev#${target.device_id} " +
                    "device=${target.device?.name ?: "?"} url=$url",
                currentState,
            )
            val result = sensorReader!!.readSensor(target)
            sensorResults.add(result)

            if (!result.success) {
                jobLog.warn(
                    "Vtask job id=${job.id} sensor $label failed dev#${target.device_id} " +
                        "url=$url error=${result.error}",
                    currentState,
                )
                return@forEach
            }

            val voltage = result.v?.toDouble()
            if (voltage == null) {
                jobLog.warn(
                    "Vtask job id=${job.id} sensor $label dev#${target.device_id} url=$url " +
                        "returned no voltage value",
                    currentState,
                )
                return@forEach
            }

            val inRange = isVoltageInRange(voltage)
            val resultState = "sensor $label v=$voltage inRange=$inRange"
            currentState = resultState
            jobLog.info(
                "Vtask job id=${job.id} sensor $label dev#${target.device_id} url=$url " +
                    "v=$voltage range=${job.vlow}-${job.vhigh} inRange=$inRange",
                resultState,
            )

            if (inRange) {
                voltageInRange = true
            }
        }

        return voltageInRange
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
                sensorType = "volt",
                readPath = "/",
            ),
        )
    }

    private fun isVoltageInRange(voltage: Double): Boolean {
        val low = job.vlow?.toDouble()
        val high = job.vhigh?.toDouble()
        if (low == null && high == null) {
            return true
        }
        if (low != null && voltage < low) {
            return false
        }
        if (high != null && voltage > high) {
            return false
        }
        return true
    }

    private fun sensorLabel(target: JobSensor): String =
        target.name ?: target.device?.name ?: target.device_id?.toString() ?: "sensor"

    private fun sensorUrl(target: JobSensor): String {
        val ip = target.device?.ip?.trim().orEmpty()
        if (ip.isEmpty()) return "missing-ip"
        val path = target.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: "/"
        return "http://$ip$path"
    }

    private fun logGpioTarget(port: JobPort, simultaneous: Boolean) {
        val ip = port.device?.ip?.trim().orEmpty()
        val portName = port.port?.trim().orEmpty()
        val value = port.resolveValue()
        val delay = DevicePortRunner.deviceDelaySec(port.runtime, job.runtime)
        val wait = if (simultaneous) 0L else port.waittime?.coerceAtLeast(0) ?: 0L
        val url =
            if (ip.isNotEmpty() && portName.isNotEmpty()) {
                DevicePortRunner.buildGpioRunUrl(ip, portName, value, delay, wait)
            } else {
                "missing-ip-or-port"
            }
        val state = "GPIO $portName=$value ip=$ip"
        jobLog.info(
            "Vtask job id=${job.id} GPIO target port=$portName=$value " +
                "dev#${port.device_id} device=${port.device?.name ?: "?"} ip=$ip url=$url",
            state,
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(VtaskJobWorker::class.java)

        const val JOB_TYPE_NAME = "vtask"
    }
}
