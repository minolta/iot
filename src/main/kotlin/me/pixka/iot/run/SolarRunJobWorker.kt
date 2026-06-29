package me.pixka.iot.run

import me.pixka.iot.d.Device
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobSensor
import me.pixka.iot.o.PortJobCondition
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceService
import me.pixka.iot.s.SolarService
import org.slf4j.LoggerFactory
import java.util.Date

class SolarRunJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val sensors: List<JobSensor> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val solarService: SolarService,
    private val deviceService: DeviceService,
    private val portStatusReader: DevicePortStatusReader,
    private val portRunner: DevicePortRunner? = null,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private var runCheck: SolarRunCheck? = null
    private var skipMessage: String? = null
    private var sensorReadSummary: String? = null
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        skipMessage = "stopped: outside time range"
        updateState(null)
        logger.info("SolarRun job id=${job.id} stopped - outside time range")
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
            sensorReadSummary = null
            updateState("started")
            logger.info("SolarRun job id=${job.id} name=${job.name}")

            if (!checkTimeService.checkTime(job)) {
                skipJob("skipped: outside time range")
                logger.info("SolarRun job id=${job.id} skipped - outside time range")
                return
            }

            if (!solarService.canRunSolar()) {
                runCheck = SolarRunCheck(
                    solarCanRun = false,
                    portConditionsMatch = false,
                )
                updateState(null)
                skipJob("skipped: solarCanRun=false")
                logger.info("SolarRun job id=${job.id} skipped - solarCanRun=false")
                return
            }

            if (SolarConfigParser.isNotRunDay(job.description)) {
                val notRunDays = SolarConfigParser.parseNotRunDays(job.description)
                skipJob("skipped: today in notrun $notRunDays")
                logger.info("SolarRun job id=${job.id} skipped - today in notrun days $notRunDays")
                return
            }

            runCheck = evaluateRunCheck()
            updateState(null)

            if (!runCheck!!.canRunPorts()) {
                skipJob(runCheck!!.skipReason())
                logger.info(
                    "SolarRun job id=${job.id} not running ports - solarCanRun=${runCheck!!.solarCanRun} " +
                        "portMatch=${runCheck!!.portConditionsMatch} expected=${runCheck!!.expectedPorts} " +
                        "actual=${runCheck!!.actualPorts} error=${runCheck!!.error}",
                )
                return
            }

            if (!solarService.canRunSolar()) {
                skipJob("skipped: solarCanRun=false before ports")
                logger.info("SolarRun job id=${job.id} blocked - solarCanRun became false")
                return
            }

            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPorts.isEmpty()) {
                skipJob("skipped: checks passed but no ports configured")
                logger.info("SolarRun job id=${job.id} checks passed but no ports configured")
                return
            }

            updateState("running ports")
            refreshPortDevices(enabledPorts)
            JobPortSupport.runPorts(
                jobId = job.id,
                ports = enabledPorts,
                portRunner = portRunner,
                shouldContinue = { isActive() },
                onStateChange = { phase -> updateState(phase) },
                waitLocally = false,
                usePortDeviceTiming = false,
                fallbackRuntime = job.runtime,
            )
            finishCycle("completed: ports executed")
            logger.info("SolarRun job id=${job.id} completed - ports executed")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            updateState("interrupted")
            logger.warn("SolarRun job id=${job.id} interrupted")
        } catch (e: Exception) {
            updateState("error: ${e.message}")
            logger.error("SolarRun job id=${job.id} failed: ${e.message}")
        } finally {
            running = false
        }
    }

    private fun evaluateRunCheck(): SolarRunCheck {
        val conditions = PortJobConditionParser.parse(job.description)
        if (conditions.isEmpty()) {
            return SolarRunCheck(
                solarCanRun = true,
                portConditionsMatch = false,
                expectedPorts = emptyList(),
                error = "description must contain port conditions like port,fastport,0",
            )
        }

        val sensorPorts = readPortsFromSensors(conditions)
        if (sensorPorts.error != null) {
            return SolarRunCheck(
                solarCanRun = true,
                portConditionsMatch = false,
                expectedPorts = conditions,
                actualPorts = sensorPorts.ports,
                error = sensorPorts.error,
            )
        }

        val portConditionsMatch = PortConditionSupport.conditionsMatch(sensorPorts.ports, conditions)
        return SolarRunCheck(
            solarCanRun = true,
            portConditionsMatch = portConditionsMatch,
            expectedPorts = conditions,
            actualPorts = sensorPorts.ports,
        )
    }

    private fun isActive(): Boolean = activeCheck.isActive()

    private fun updateState(phase: String?) {
        currentState = formatState(phase)
    }

    private fun formatState(phase: String?): String {
        val parts = mutableListOf(solarService.statusLine())
        sensorReadSummary?.let { parts.add(it) }
        runCheck?.portStatusText()?.let { parts.add(it) }
        skipMessage?.let { parts.add(it) }
        phase?.let { parts.add(it) }
        return parts.joinToString(" | ")
    }

    private fun formatPorts(ports: Map<String, Int>): String =
        if (ports.isEmpty()) {
            "-"
        } else {
            ports.entries.joinToString(",") { "${it.key}=${it.value}" }
        }

    private fun skipJob(reason: String) {
        skipMessage = reason
        currentState = "notrun"
        isWaiting = true
        updateState(null)
        JobWorkerSupport.finishCycle(job, { phase -> updateState(phase) }, { isWaiting = true }) { isActive() }
        if (isActive()) {
            updateState(null)
        }
    }

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(job, { phase -> updateState(phase) }, { isWaiting = true }) { isActive() }
        if (isActive()) {
            updateState(finalState)
        }
    }

    private fun readPortsFromSensors(conditions: List<PortJobCondition>): SensorPortReadResult {
        val fieldNames = conditions.map { it.port }.toSet()
        val targets = sensorTargets()
        if (targets.isEmpty()) {
            return SensorPortReadResult(error = "No sensors or device configured")
        }

        val merged = mutableMapOf<String, Int>()
        val summaries = mutableListOf<String>()
        targets.forEach { sensor ->
            if (!isActive()) return SensorPortReadResult(ports = merged)
            val device = resolveSensorDevice(sensor)
                ?: return SensorPortReadResult(error = "Sensor device missing for ${sensor.name ?: sensor.id}")
            val path = sensor.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: "/"
            val label = sensorLabel(sensor, device)
            val url = buildReadUrl(device, path)
            val fieldsText = fieldNames.joinToString(",")

            sensorReadSummary = summaries.joinToString(" | ").let { existing ->
                val pending = "reading $label dev#${device.id} ip=${device.ip} url=$url fields=$fieldsText"
                if (existing.isBlank()) pending else "$existing | $pending"
            }
            updateState("read port $label dev#${device.id} ip=${device.ip}")

            logger.info(
                "SolarRun job id=${job.id} reading port status label=$label dev#${device.id} " +
                    "ip=${device.ip} url=$url fields=$fieldsText",
            )

            val status = portStatusReader.readPortStatus(device, path, fieldNames)
            if (!status.success) {
                val error = status.error ?: "Failed reading $label"
                summaries.add("$label dev#${device.id} ip=${device.ip} url=$url error=$error")
                sensorReadSummary = summaries.joinToString(" | ")
                updateState(null)
                logger.warn(
                    "SolarRun job id=${job.id} port read failed label=$label dev#${device.id} " +
                        "ip=${device.ip} url=$url error=$error",
                )
                return SensorPortReadResult(
                    ports = merged,
                    error = error,
                )
            }

            merged.putAll(status.ports)
            val resultText = formatPorts(status.ports)
            summaries.add("$label dev#${device.id} ip=${device.ip} url=$url -> $resultText")
            sensorReadSummary = summaries.joinToString(" | ")
            updateState(null)
            logger.info(
                "SolarRun job id=${job.id} port read ok label=$label dev#${device.id} " +
                    "ip=${device.ip} url=$url result=$resultText",
            )
        }
        return SensorPortReadResult(ports = merged)
    }

    private fun sensorTargets(): List<JobSensor> {
        val enabled = sensors.filter { it.enable != false }
        if (enabled.isNotEmpty()) {
            return enabled
        }

        val device = resolveJobDevice() ?: return emptyList()
        return listOf(
            JobSensor(
                device = device,
                device_id = device.id,
                name = device.name,
                sensorType = "generic",
                readPath = "/",
            ),
        )
    }

    private fun resolveJobDevice() =
        JobDeviceResolver.resolve(deviceService, job.device, job.device_id)

    private fun resolveSensorDevice(sensor: JobSensor) =
        JobDeviceResolver.resolve(deviceService, sensor.device, sensor.device_id)

    private fun refreshPortDevices(ports: List<JobPort>) {
        ports.forEach { port ->
            JobDeviceResolver.resolve(deviceService, port.device, port.device_id)?.let { device ->
                port.device = device
                port.device_id = device.id
            }
        }
    }

    private fun buildReadUrl(device: Device, path: String): String {
        val ip = device.ip?.trim().orEmpty()
        val readPath = path.trim().takeIf { it.isNotEmpty() } ?: "/"
        return "http://$ip$readPath"
    }

    private fun sensorLabel(sensor: JobSensor, device: Device): String =
        sensor.name?.trim()?.takeIf { it.isNotEmpty() }
            ?: device.name?.trim()?.takeIf { it.isNotEmpty() }
            ?: device.ip?.trim()?.takeIf { it.isNotEmpty() }
            ?: sensor.device_id?.toString()
            ?: device.id.toString()

    private data class SolarRunCheck(
        val solarCanRun: Boolean,
        val portConditionsMatch: Boolean,
        val expectedPorts: List<PortJobCondition> = emptyList(),
        val actualPorts: Map<String, Int> = emptyMap(),
        val error: String? = null,
    ) {
        fun canRunPorts(): Boolean =
            solarCanRun && portConditionsMatch && error == null

        fun portStatusText(): String {
            val expected = PortConditionSupport.formatConditions(expectedPorts)
            val actual = if (actualPorts.isEmpty()) {
                "-"
            } else {
                actualPorts.entries.joinToString(",") { "${it.key}=${it.value}" }
            }
            return buildString {
                append("solarCanRun=$solarCanRun portMatch=$portConditionsMatch")
                if (expected.isNotEmpty()) append(" expected=$expected actual=$actual")
                error?.let { append(" error=$it") }
            }
        }

        fun skipReason(): String = when {
            error != null -> "skipped: $error"
            !solarCanRun -> "skipped: solarCanRun=false"
            !portConditionsMatch -> "skipped: portMatch=false"
            else -> "skipped"
        }
    }

    private data class SensorPortReadResult(
        val ports: Map<String, Int> = emptyMap(),
        val error: String? = null,
    )

    companion object {
        private val logger = LoggerFactory.getLogger(SolarRunJobWorker::class.java)

        const val JOB_TYPE_NAME = "solar"
    }
}
