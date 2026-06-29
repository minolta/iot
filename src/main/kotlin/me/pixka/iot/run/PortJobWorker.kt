package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.o.PortJobCondition
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceService
import me.pixka.iot.s.JobLogService
import org.slf4j.LoggerFactory
import java.util.Date

class PortJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val deviceService: DeviceService,
    private val portStatusReader: DevicePortStatusReader,
    private val jobLogService: JobLogService,
    private val portRunner: DevicePortRunner? = null,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private val jobLog = JobRunLogger(job, jobLogService, logger)
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        jobLog.info("PortJob id=${job.id} stopped - outside time range", currentState)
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
            jobLog.info("PortJob id=${job.id} name=${job.name}", currentState)

            if (!checkTimeService.checkTime(job)) {
                finishCycle("skipped: outside time range")
                jobLog.info("PortJob id=${job.id} skipped - outside time range", currentState)
                return
            }

            val conditions = PortJobConditionParser.parse(job.description)
            if (conditions.isEmpty()) {
                finishCycle("skipped: no port conditions in description")
                jobLog.warn(
                    "PortJob id=${job.id} skipped - description must contain conditions like port,D6,0 or port,D6,0|PALAlle",
                    currentState,
                )
                return
            }
            jobLog.info(
                "PortJob id=${job.id} conditions=${PortConditionSupport.formatConditions(conditions)}",
                currentState,
            )

            val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id)
            if (device == null) {
                finishCycle("error: job device missing")
                jobLog.error("PortJob id=${job.id} failed - job device not configured", currentState)
                return
            }
            job.device = device

            val statusUrl = "http://${device.ip?.trim() ?: "?"}/"
            currentState = "read port status ${device.name ?: device.ip} dev#${device.id} ip=${device.ip}"
            jobLog.info(
                "PortJob id=${job.id} reading port status dev#${device.id} " +
                    "device=${device.name ?: "?"} ip=${device.ip} url=$statusUrl",
                currentState,
            )
            val status = portStatusReader.readPortStatus(device)
            if (!status.success) {
                finishCycle("error: ${status.error}")
                jobLog.warn(
                    "PortJob id=${job.id} failed reading port status dev#${device.id} url=$statusUrl error=${status.error}",
                    currentState,
                )
                return
            }

            jobLog.info(
                "PortJob id=${job.id} port status dev#${device.id} actual=${status.ports} " +
                    "expected=${PortConditionSupport.formatConditions(conditions)}",
                currentState,
            )

            val matched = PortConditionSupport.conditionsMatch(status.ports, conditions)
            if (!matched) {
                isWaiting = true
                finishCycle("notrun")
                jobLog.info(
                    "PortJob id=${job.id} port conditions not matched - expected=${PortConditionSupport.formatConditions(conditions)} " +
                        "actual=${status.ports}",
                    currentState,
                )
                return
            }

            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPorts.isEmpty()) {
                finishCycle("completed: port conditions matched, no ports configured")
                jobLog.info("PortJob id=${job.id} conditions matched but no ports configured", currentState)
                return
            }

            enabledPorts.forEach { port ->
                JobDeviceResolver.resolve(deviceService, port.device, port.device_id)?.let { target ->
                    port.device = target
                    port.device_id = target.id
                }
                if (port.device == null) {
                    port.device = device
                    port.device_id = device.id
                }
            }

            val simultaneous = PortJobModeParser.isSimultaneousPortsForRun(
                job.description,
                enabledPorts.size,
                conditions,
            )
            currentState = if (simultaneous) "running ports (multi)" else "running ports"
            if (simultaneous) {
                jobLog.info(
                    "PortJob id=${job.id} simultaneous port mode - fire all ports, " +
                        "job runtime=${job.runtime ?: 0}s waittime=${job.waittime ?: 0}s",
                    currentState,
                )
            }
            logGpioTargets(enabledPorts, simultaneous)
            JobPortSupport.runPorts(
                jobId = job.id,
                ports = enabledPorts,
                portRunner = portRunner,
                shouldContinue = { isActive() },
                waitLocally = !simultaneous,
                usePortDeviceTiming = false,
                simultaneous = simultaneous,
                fallbackRuntime = job.runtime,
                onStateChange = { phase ->
                    currentState = phase
                    jobLog.info("PortJob id=${job.id} GPIO $phase", phase)
                },
            )
            finishCycle("completed: port conditions matched, ports executed")
            jobLog.info("PortJob id=${job.id} completed - ports executed", currentState)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            jobLog.warn("PortJob id=${job.id} interrupted", currentState)
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            jobLog.error("PortJob id=${job.id} failed: ${e.message}", currentState)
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
                jobLog.info("PortJob id=${job.id} $phase", phase)
            },
            onWaitStart = { isWaiting = true },
            shouldContinue = { isActive() }
        )
        if (isActive()) {
            currentState = finalState
        }
    }

    private fun logGpioTargets(ports: List<JobPort>, simultaneous: Boolean) {
        jobLog.info("PortJob id=${job.id} calling ${ports.size} GPIO target(s) simultaneous=$simultaneous", currentState)
        ports.forEach { port ->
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
                "PortJob id=${job.id} GPIO target port=$portName=$value " +
                    "dev#${port.device_id} device=${port.device?.name ?: "?"} ip=$ip url=$url",
                state,
            )
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(PortJobWorker::class.java)

        const val JOB_TYPE_NAME = "portjob"
    }
}
