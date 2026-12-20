package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobPump
import me.pixka.iot.d.JobSensor
import me.pixka.iot.o.SensorReadResult
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceSensorReader
import me.pixka.iot.s.DeviceService
import me.pixka.iot.s.HumidityCacheService
import me.pixka.iot.s.JobLogService
import org.slf4j.LoggerFactory
import java.util.Date

class HumidityJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val pumps: List<JobPump> = emptyList(),
    private val sensors: List<JobSensor> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val deviceService: DeviceService,
    private val jobLogService: JobLogService,
    private val portRunner: DevicePortRunner? = null,
    private val sensorReader: DeviceSensorReader? = null,
    private val portStatusReader: DevicePortStatusReader? = null,
    private val humidityCacheService: HumidityCacheService? = null,
) : JobRunInterface {
    @Volatile
    private var running = false

    @Volatile
    private var startTime: Date? = null

    @Volatile
    private var currentState: String? = null

    @Volatile
    private var isWaiting = false

    private val sensorResults = mutableListOf<SensorReadResult>()
    private val jobLog = JobRunLogger(job, jobLogService, logger)
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        jobLog.info("Humidity job id=${job.id} stopped - outside time range", currentState)
    }

    override fun getJobId(): Long = job.id

    override fun getJob(): Job = job

    // คืน true ตลอดจนกว่า run() จะจบจริง ป้องกัน queue ดึง job ถัดไปมาซ้อนช่วง waittime
    override fun runStatus(): Boolean = running

    fun isWaitingCycle(): Boolean = running && isWaiting

    override fun setRun(running: Boolean) {
        this.running = running
        if (!running) {
            isWaiting = false
        }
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
            jobLog.info("Humidity job id=${job.id} name=${job.name}", currentState)

            if (!checkTimeService.checkTime(job)) {
                currentState = "skipped: outside time range"
                finishCycle("skipped: outside time range")
                jobLog.info("Humidity job id=${job.id} skipped - outside time range", currentState)
                return
            }

            val enabledSensors = sensors.filter { it.enable != false }
            if (enabledSensors.isEmpty()) {
                currentState = "skipped: no sensors"
                finishCycle("skipped: no sensors")
                jobLog.warn("Humidity job id=${job.id} skipped - no enabled sensors", currentState)
                return
            }

            if (!PortConditionSupport.checkJobPortConditions(job, enabledSensors, deviceService, portStatusReader, jobLog, { currentState = it })) {
                finishCycle("notrun")
                jobLog.info("Humidity job id=${job.id} finished - port conditions not matched, pumps not run", currentState)
                return
            }

            val dataSensors = enabledSensors.filter { !PortConditionSupport.isConditionSensor(it) }
            if (dataSensors.isEmpty()) {
                currentState = "skipped: no humidity sensors"
                finishCycle("skipped: no humidity sensors")
                jobLog.warn("Humidity job id=${job.id} skipped - no humidity sensors", currentState)
                return
            }

            if (sensorReader == null && humidityCacheService == null) {
                currentState = "error: sensor reader missing"
                finishCycle("error: sensor reader missing")
                jobLog.error("Humidity job id=${job.id} failed - sensor reader not configured", currentState)
                return
            }

            val humidityInRange = readHumidityAndCheckRange(dataSensors)
            if (!humidityInRange) {
                finishCycle("notrun")
                jobLog.info(
                    "Humidity job id=${job.id} finished - humidity outside range " +
                            "hlow=${job.hlow} hhigh=${job.hhigh}, pump not run",
                    currentState,
                )
                return
            }

            val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id)
            if (device == null) {
                finishCycle("error: job device missing")
                jobLog.error("Humidity job id=${job.id} failed - job device not configured", currentState)
                return
            }
            job.device = device

            val enabledPumps = resolveEnabledPumps()
            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPumps.isEmpty() && enabledPorts.isEmpty()) {
                finishCycle("completed: humidity in range, no pumps or ports configured")
                jobLog.info("Humidity job id=${job.id} humidity in range but no pumps or ports configured", currentState)
                return
            }

            val pumpSimultaneous = JobPumpTimingSupport.isSimultaneousPumpMode(job.description, enabledPumps)
            val pumpDefersToPortRuntime = JobPumpTimingSupport.pumpDefersToPortRuntime(enabledPumps)
            val portSimultaneous =
                PortJobModeParser.isSimultaneousPortsForRun(job.description, enabledPorts.size) &&
                        !pumpDefersToPortRuntime

            val staticPumps = enabledPumps.filter { it.runtime != -1L }
            if (staticPumps.isNotEmpty()) {
                staticPumps.forEach { pump ->
                    JobDeviceResolver.resolve(deviceService, pump.device, pump.device_id)?.let { target ->
                        pump.device = target
                        pump.device_id = target.id
                    }
                }
                currentState = if (pumpSimultaneous) "running pumps (multi)" else "running pumps"
                if (pumpSimultaneous) {
                    jobLog.info(
                        "Humidity job id=${job.id} simultaneous pump mode - fire all pumps, " +
                                "gpioPerPortRuntime=${pumpDefersToPortRuntime || !portSimultaneous}",
                        currentState,
                    )
                }
                logPumpTargets(staticPumps, pumpSimultaneous)
                JobPumpSupport.runPumps(
                    jobId = job.id,
                    pumps = staticPumps,
                    portRunner = portRunner,
                    shouldContinue = { isActive() },
                    simultaneous = pumpSimultaneous,
                    onStateChange = { phase ->
                        currentState = phase
                        jobLog.info("Humidity job id=${job.id} pump $phase", phase)
                    },
                    ports = enabledPorts,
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
                if (enabledPorts.size > 1) {
                    jobLog.info(
                        "Humidity job id=${job.id} ${enabledPorts.size} GPIO ports — open per port with each runtime",
                        currentState,
                    )
                } else if (pumpDefersToPortRuntime) {
                    jobLog.info(
                        "Humidity job id=${job.id} pump delay -1 — GPIO uses each port runtime",
                        currentState,
                    )
                }
                if (portSimultaneous) {
                    jobLog.info(
                        "Humidity job id=${job.id} simultaneous GPIO mode - fire all ports, " +
                                "job runtime=${job.runtime ?: 0}s waittime=${job.waittime ?: 0}s",
                        currentState,
                    )
                }
                logGpioTargets(enabledPorts, portSimultaneous)
                val deferredPumps = enabledPumps.filter { it.runtime == -1L }
                JobPortSupport.runPorts(
                    jobId = job.id,
                    ports = enabledPorts,
                    portRunner = portRunner,
                    shouldContinue = { isActive() },
                    waitLocally = !portSimultaneous,
                    usePortDeviceTiming = !portSimultaneous,
                    simultaneous = portSimultaneous,
                    onStateChange = { phase ->
                        currentState = phase
                        jobLog.info("Humidity job id=${job.id} GPIO $phase", phase)
                    },
                    onPortStart = { port ->
                        if (deferredPumps.isNotEmpty()) {
                            val tempPumps = deferredPumps.map { pump ->
                                JobPump(
                                    id = pump.id,
                                    job = pump.job,
                                    job_id = pump.job_id,
                                    device = pump.device,
                                    device_id = pump.device_id,
                                    port = pump.port,
                                    value = pump.value,
                                    runtime = port.runtime ?: 0L,
                                    enable = pump.enable,
                                )
                            }
                            tempPumps.forEach { tempPump ->
                                JobDeviceResolver.resolve(deviceService, tempPump.device, tempPump.device_id)?.let { target ->
                                    tempPump.device = target
                                    tempPump.device_id = target.id
                                }
                            }
                            JobPumpSupport.runPumps(
                                jobId = job.id,
                                pumps = tempPumps,
                                portRunner = portRunner,
                                shouldContinue = { isActive() },
                                simultaneous = false,
                                onStateChange = { phase ->
                                    jobLog.info("Humidity job id=${job.id} pump $phase", phase)
                                }
                            )
                        }
                    }
                )
            }

            finishCycle("completed: humidity in range, pumps executed")
            jobLog.info("Humidity job id=${job.id} completed - pumps/ports executed", currentState)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            jobLog.warn("Humidity job id=${job.id} interrupted", currentState)
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            jobLog.error("Humidity job id=${job.id} failed: ${e.message}", currentState)
            finishCycle(currentState ?: "error")
        } finally {
            isWaiting = false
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
        try {
            JobWorkerSupport.finishCycle(
                job = job,
                onStateChange = { phase ->
                    currentState = phase
                    jobLog.info("Humidity job id=${job.id} $phase", phase)
                },
                onWaitStart = { isWaiting = true },
                shouldContinue = { isActive() }
            )
            currentState = finalState
        } finally {
            isWaiting = false
        }
    }

    private fun sensorLabel(target: JobSensor): String =
        target.name ?: target.device?.name ?: target.device_id?.toString() ?: "sensor"

    private fun sensorUrl(target: JobSensor): String {
        val ip = target.device?.ip?.trim().orEmpty()
        if (ip.isEmpty()) return "missing-ip"
        val path = target.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: "/"
        return "http://$ip$path"
    }

    private fun logPumpTargets(pumps: List<JobPump>, simultaneous: Boolean) {
        jobLog.info("Humidity job id=${job.id} calling ${pumps.size} pump target(s) simultaneous=$simultaneous")
        pumps.forEach { pump ->
            val ip = pump.device?.ip?.trim().orEmpty()
            val portKey = pump.port?.trim().orEmpty()
            val delay = JobPumpTimingSupport.deviceDelaySec(pump.runtime)
            val url =
                if (ip.isNotEmpty() && portKey.isNotEmpty()) {
                    DevicePortRunner.buildDirectRunUrl(ip, portKey, pump.value ?: 1, delay)
                } else {
                    "missing-ip-or-port"
                }
            val state = "pump $portKey=${pump.value ?: 1} ip=$ip"
            jobLog.info(
                "Humidity job id=${job.id} pump target port=$portKey=${pump.value ?: 1} " +
                        "dev#${pump.device_id} device=${pump.device?.name ?: "?"} ip=$ip url=$url",
                state,
            )
        }
    }

    private fun logGpioTargets(ports: List<JobPort>, simultaneous: Boolean) {
        jobLog.info("Humidity job id=${job.id} calling ${ports.size} GPIO target(s) simultaneous=$simultaneous")
        ports.forEach { port ->
            val ip = port.device?.ip?.trim().orEmpty()
            val portName = port.port?.trim().orEmpty()
            val value = port.resolveValue()
            val delay = DevicePortRunner.deviceDelaySec(port.runtime)
            val wait = if (simultaneous) 0L else port.waittime?.coerceAtLeast(0) ?: 0L
            val url =
                if (ip.isNotEmpty() && portName.isNotEmpty()) {
                    DevicePortRunner.buildGpioRunUrl(ip, portName, value, delay, wait)
                } else {
                    "missing-ip-or-port"
                }
            val state = "GPIO $portName=$value ip=$ip"
            jobLog.info(
                "Humidity job id=${job.id} GPIO target port=$portName=$value " +
                        "dev#${port.device_id} device=${port.device?.name ?: "?"} ip=$ip url=$url",
                state,
            )
        }
    }

    private fun readHumidityAndCheckRange(enabledSensors: List<JobSensor>): Boolean {
        var humidityInRange = false

        enabledSensors.forEach { target ->
            if (!isActive()) return humidityInRange
            val label = sensorLabel(target)
            val url = sensorUrl(target)
            currentState = "read humidity $label ip=${target.device?.ip ?: "?"}"
            jobLog.info(
                "Humidity job id=${job.id} calling sensor $label dev#${target.device_id} " +
                        "device=${target.device?.name ?: "?"} url=$url",
                currentState,
            )

            if (sensorReader == null) {
                val cached = humidityCacheService?.getFromSensor(job.id, target)
                val humidity = cached?.humidity
                if (humidity == null) {
                    jobLog.warn(
                        "Humidity job id=${job.id} sensor $label dev#${target.device_id} " +
                                "no cached humidity (sensorReader missing)",
                        currentState,
                    )
                    return@forEach
                }
                val inRange = isHumidityInRange(humidity)
                val resultState = "sensor $label h=$humidity t=${cached.temperature} (cache) inRange=$inRange"
                currentState = resultState
                jobLog.info(
                    "Humidity job id=${job.id} sensor $label dev#${target.device_id} " +
                            "h=$humidity t=${cached.temperature} (from cache) range=${job.hlow}-${job.hhigh} inRange=$inRange",
                    resultState,
                )
                if (inRange) {
                    humidityInRange = true
                }
                return@forEach
            }

            val result = sensorReader.readSensor(target)
            sensorResults.add(result)

            if (!result.success) {
                val cached = humidityCacheService?.getFromSensor(job.id, target)
                val fallbackHumidity = cached?.humidity
                if (fallbackHumidity != null) {
                    val inRange = isHumidityInRange(fallbackHumidity)
                    val resultState = "sensor $label h=$fallbackHumidity t=${cached.temperature} (cache fallback) inRange=$inRange"
                    currentState = resultState
                    jobLog.warn(
                        "Humidity job id=${job.id} sensor $label read failed (${result.error}), " +
                                "using cached h=$fallbackHumidity t=${cached.temperature} range=${job.hlow}-${job.hhigh} inRange=$inRange",
                        resultState,
                    )
                    if (inRange) {
                        humidityInRange = true
                    }
                    return@forEach
                }

                val errorMsg = "Sensor $label failed dev#${target.device_id} url=$url error=${result.error}"
                currentState = "error: $errorMsg"
                jobLog.error(
                    "Humidity job id=${job.id} $errorMsg",
                    currentState,
                )
                throw RuntimeException("IO Error: $errorMsg")
            }

            val humidity = result.h?.toDouble()
            val temperature = result.t?.toDouble()
            if (humidity != null || temperature != null) {
                humidityCacheService?.putFromSensor(
                    jobId = job.id,
                    sensor = target,
                    humidity = humidity,
                    temperature = temperature,
                )
            }

            val resolvedHumidity = humidity ?: humidityCacheService?.getFromSensor(job.id, target)?.humidity
            if (resolvedHumidity == null) {
                jobLog.warn(
                    "Humidity job id=${job.id} sensor $label dev#${target.device_id} url=$url " +
                            "returned no humidity value",
                    currentState,
                )
                return@forEach
            }

            val inRange = isHumidityInRange(resolvedHumidity)
            val resultState = "sensor $label h=$resolvedHumidity t=$temperature inRange=$inRange"
            currentState = resultState
            jobLog.info(
                "Humidity job id=${job.id} sensor $label dev#${target.device_id} url=$url " +
                        "h=$resolvedHumidity t=$temperature range=${job.hlow}-${job.hhigh} inRange=$inRange",
                resultState,
            )

            if (inRange) {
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