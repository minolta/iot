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



class TempJobWorker(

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

        jobLog.info("TempWork job id=${job.id} stopped - outside time range", currentState)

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

            jobLog.info("TempWork job id=${job.id} name=${job.name}", currentState)



            if (!checkTimeService.checkTime(job)) {

                currentState = "skipped: outside time range"

                jobLog.info("TempWork job id=${job.id} skipped - outside time range", currentState)

                return

            }



            val enabledSensors = sensorTargets()

            if (enabledSensors.isEmpty()) {

                currentState = "skipped: no sensors"

                jobLog.warn("TempWork job id=${job.id} skipped - no enabled sensors", currentState)

                return

            }



            if (!checkPortConditions(enabledSensors)) {

                isWaiting = true

                finishCycle("notrun")

                jobLog.info(

                    "TempWork job id=${job.id} finished - port conditions not matched, ports not run",

                    currentState,

                )

                return

            }



            if (sensorReader == null) {

                currentState = "error: sensor reader missing"

                jobLog.error("TempWork job id=${job.id} failed - sensor reader not configured", currentState)

                return

            }



            val tempSensors = tempSensorTargets(enabledSensors)

            if (tempSensors.isEmpty()) {

                currentState = "skipped: no temperature sensors"

                jobLog.warn("TempWork job id=${job.id} skipped - no temperature sensors", currentState)

                return

            }



            val temperatureInRange = readTemperatureAndCheckRange(tempSensors)

            if (!temperatureInRange) {

                isWaiting = true

                finishCycle("notrun")

                jobLog.info(

                    "TempWork job id=${job.id} finished - temperature outside range " +

                        "tlow=${job.tlow} thigh=${job.thigh}, ports not run",

                    currentState,

                )

                return

            }



            val enabledPorts = ports.filter { it.enable != false }

            if (enabledPorts.isEmpty()) {

                finishCycle("completed: temperature in range, no ports")

                jobLog.info("TempWork job id=${job.id} temperature in range but no ports configured", currentState)

                return

            }



            val jobDevice = JobDeviceResolver.resolve(deviceService, job.device, job.device_id)

            if (jobDevice == null) {

                finishCycle("error: job device missing")

                jobLog.error("TempWork job id=${job.id} failed - job device not configured", currentState)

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

                    "TempWork job id=${job.id} simultaneous GPIO mode - fire all ports, " +

                        "job runtime=${job.runtime ?: 0}s waittime=${job.waittime ?: 0}s",

                    currentState,

                )

            }

            jobLog.info(

                "TempWork job id=${job.id} calling ${enabledPorts.size} GPIO target(s) " +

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

                    jobLog.info("TempWork job id=${job.id} GPIO $phase", phase)

                },

            )

            finishCycle("completed: temperature in range, ports executed")

            jobLog.info("TempWork job id=${job.id} completed - ports executed", currentState)

        } catch (e: InterruptedException) {

            Thread.currentThread().interrupt()

            currentState = "interrupted"

            jobLog.warn("TempWork job id=${job.id} interrupted", currentState)

        } catch (e: Exception) {

            currentState = "error: ${e.message}"

            jobLog.error("TempWork job id=${job.id} failed: ${e.message}", currentState)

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
                jobLog.info("TempWork job id=${job.id} $phase", phase)
            },
            onWaitStart = { isWaiting = true },
            shouldContinue = { isActive() }
        )

        if (isActive()) {

            currentState = finalState

        }

    }



    private fun checkPortConditions(enabledSensors: List<JobSensor>): Boolean {

        enabledSensors.forEach { sensor ->

            val isIoType = sensor.sensorType?.lowercase()?.let { it == "i/o" || it == "io" } == true

            val requestedPorts = PortConditionSupport.extractRequestedPorts(sensor.name)

            if (isIoType || requestedPorts.isNotEmpty()) {

                val device = JobDeviceResolver.resolve(deviceService, sensor.device, sensor.device_id) ?: sensor.device

                if (device == null) {

                    currentState = "error: sensor device missing for condition ${sensor.name}"

                    jobLog.error("TempWork job id=${job.id} failed - device missing for sensor condition ${sensor.name}", currentState)

                    return false

                }

                sensor.device = device

                sensor.device_id = device.id



                if (portStatusReader == null) {

                    currentState = "error: port status reader missing"

                    jobLog.error("TempWork job id=${job.id} failed - port status reader missing", currentState)

                    return false

                }



                val path = sensor.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: "/"

                currentState = "read port status ${sensor.name} dev#${device.id} ip=${device.ip}"

                jobLog.info(

                    "TempWork job id=${job.id} checking port condition ${sensor.name} dev#${device.id} " +

                        "ip=${device.ip} path=$path fields=${if (requestedPorts.isEmpty()) "all" else requestedPorts.joinToString(",")}",

                    currentState,

                )



                val status = portStatusReader.readPortStatus(device, path, requestedPorts)

                if (!status.success) {

                    currentState = "error: ${status.error}"

                    jobLog.warn(

                        "TempWork job id=${job.id} failed reading port status for sensor ${sensor.name} " +

                            "dev#${device.id} error=${status.error}",

                        currentState,

                    )

                    return false

                }



                val matched = PortConditionSupport.evaluateConditionExpression(status.ports, sensor.name)

                jobLog.info(

                    "TempWork job id=${job.id} sensor ${sensor.name} port status actual=${status.ports} matched=$matched",

                    currentState,

                )



                if (!matched) {

                    return false

                }

            }

        }



        val descConditions = PortJobConditionParser.parse(job.description)

        if (descConditions.isNotEmpty()) {

            val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id) ?: job.device

            if (device == null) {

                currentState = "error: job device missing for port condition"

                jobLog.error("TempWork job id=${job.id} failed - job device missing", currentState)

                return false

            }

            job.device = device

            job.device_id = device.id



            if (portStatusReader == null) {

                currentState = "error: port status reader missing"

                jobLog.error("TempWork job id=${job.id} failed - port status reader missing", currentState)

                return false

            }



            val statusUrl = "http://${device.ip?.trim() ?: "?"}/"

            currentState = "read port status dev#${device.id} ip=${device.ip}"

            jobLog.info(

                "TempWork job id=${job.id} checking description port conditions dev#${device.id} url=$statusUrl",

                currentState,

            )



            val status = portStatusReader.readPortStatus(device)

            if (!status.success) {

                currentState = "error: ${status.error}"

                jobLog.warn(

                    "TempWork job id=${job.id} failed reading port status dev#${device.id} error=${status.error}",

                    currentState,

                )

                return false

            }



            val matched = PortConditionSupport.evaluateConditionExpression(status.ports, job.description)

            jobLog.info(

                "TempWork job id=${job.id} description port status actual=${status.ports} matched=$matched",

                currentState,

            )



            if (!matched) {

                return false

            }

        }



        return true

    }



    private fun tempSensorTargets(enabledSensors: List<JobSensor>): List<JobSensor> {

        val nonConditionSensors = enabledSensors.filter { sensor ->

            val isIoType = sensor.sensorType?.lowercase()?.let { it == "i/o" || it == "io" } == true

            !isIoType && PortConditionSupport.extractRequestedPorts(sensor.name).isEmpty()

        }

        if (nonConditionSensors.isNotEmpty()) {

            return nonConditionSensors

        }



        val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id) ?: job.device

        if (device != null) {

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



        return emptyList()

    }



    private fun readTemperatureAndCheckRange(enabledSensors: List<JobSensor>): Boolean {

        var temperatureInRange = false



        enabledSensors.forEach { target ->

            if (!isActive()) return temperatureInRange

            val label = sensorLabel(target)

            val url = sensorUrl(target)

            currentState = "read temperature $label ip=${target.device?.ip ?: "?"}"

            jobLog.info(

                "TempWork job id=${job.id} calling sensor $label dev#${target.device_id} " +

                    "device=${target.device?.name ?: "?"} url=$url",

                currentState,

            )

            val result = sensorReader!!.readSensor(target)

            sensorResults.add(result)



            if (!result.success) {

                jobLog.warn(

                    "TempWork job id=${job.id} sensor $label failed dev#${target.device_id} " +

                        "url=$url error=${result.error}",

                    currentState,

                )

                return@forEach

            }



            val temperature = result.t?.toDouble()

            if (temperature == null) {

                jobLog.warn(

                    "TempWork job id=${job.id} sensor $label dev#${target.device_id} url=$url " +

                        "returned no temperature value",

                    currentState,

                )

                return@forEach

            }



            val inRange = isTemperatureInRange(temperature)

            val resultState = "sensor $label t=$temperature inRange=$inRange"

            currentState = resultState

            jobLog.info(

                "TempWork job id=${job.id} sensor $label dev#${target.device_id} url=$url " +

                    "t=$temperature range=${job.tlow}-${job.thigh} inRange=$inRange",

                resultState,

            )



            if (inRange) {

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

            "TempWork job id=${job.id} GPIO target port=$portName=$value " +

                "dev#${port.device_id} device=${port.device?.name ?: "?"} ip=$ip url=$url",

            state,

        )

    }



    companion object {

        private val logger = LoggerFactory.getLogger(TempJobWorker::class.java)



        const val JOB_TYPE_NAME = "tempwork"

    }

}


