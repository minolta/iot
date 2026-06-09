package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.o.PortJobCondition
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceService
import org.slf4j.LoggerFactory
import java.util.Date

class PortJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val deviceService: DeviceService,
    private val portStatusReader: DevicePortStatusReader,
    private val portRunner: DevicePortRunner? = null,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private val activeCheck = ScheduledJobActive(job, checkTimeService, { running }) {
        currentState = "stopped: outside time range"
        logger.info("PortJob id=${job.id} stopped - outside time range")
    }

    override fun getJobId(): Long = job.id

    override fun getJob(): Job = job

    override fun runStatus(): Boolean = running

    override fun setRun(running: Boolean) {
        this.running = running
    }

    override fun state(): String? = currentState

    override fun startRun(): Date? = startTime

    override fun run() {
        running = true
        startTime = Date()
        try {
            currentState = "started"
            logger.info("PortJob id=${job.id} name=${job.name}")

            if (!checkTimeService.checkTime(job)) {
                finishCycle("skipped: outside time range")
                logger.info("PortJob id=${job.id} skipped - outside time range")
                return
            }

            val conditions = PortJobConditionParser.parse(job.description)
            if (conditions.isEmpty()) {
                finishCycle("skipped: no port conditions in description")
                logger.warn(
                    "PortJob id=${job.id} skipped - description must contain conditions like port,D6,0 or port,D6,0|PALAlle",
                )
                return
            }

            val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id)
            if (device == null) {
                finishCycle("error: job device missing")
                logger.error("PortJob id=${job.id} failed - job device not configured")
                return
            }
            job.device = device

            currentState = "read port status ${device.name ?: device.ip} dev#${device.id} ip=${device.ip}"
            logger.info(
                "PortJob id=${job.id} reading port status dev#${device.id} ip=${device.ip} url=http://${device.ip}/",
            )
            val status = portStatusReader.readPortStatus(device)
            if (!status.success) {
                finishCycle("error: ${status.error}")
                logger.warn("PortJob id=${job.id} failed reading port status: ${status.error}")
                return
            }

            val matched = PortConditionSupport.conditionsMatch(status.ports, conditions)
            if (!matched) {
                finishCycle("completed: port conditions not matched, ports skipped")
                logger.info(
                    "PortJob id=${job.id} port conditions not matched - expected=${PortConditionSupport.formatConditions(conditions)} " +
                        "actual=${status.ports}",
                )
                return
            }

            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPorts.isEmpty()) {
                finishCycle("completed: port conditions matched, no ports configured")
                logger.info("PortJob id=${job.id} conditions matched but no ports configured")
                return
            }

            enabledPorts.forEach { port ->
                JobDeviceResolver.resolve(deviceService, port.device, port.device_id)?.let { target ->
                    port.device = target
                    port.device_id = target.id
                }
            }

            val simultaneous = PortJobModeParser.isSimultaneousPorts(job.description, conditions)
            currentState = if (simultaneous) "running ports (multi)" else "running ports"
            if (simultaneous) {
                logger.info(
                    "PortJob id=${job.id} simultaneous port mode - fire all ports, " +
                        "job runtime=${job.runtime ?: 0}s waittime=${job.waittime ?: 0}s",
                )
            }
            JobPortSupport.runPorts(
                jobId = job.id,
                ports = enabledPorts,
                portRunner = portRunner,
                shouldContinue = { isActive() },
                waitLocally = !simultaneous,
                usePortDeviceTiming = !simultaneous,
                onStateChange = { currentState = it },
            )
            finishCycle("completed: port conditions matched, ports executed")
            logger.info("PortJob id=${job.id} completed - ports executed")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            logger.warn("PortJob id=${job.id} interrupted")
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            logger.error("PortJob id=${job.id} failed: ${e.message}")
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

    companion object {
        private val logger = LoggerFactory.getLogger(PortJobWorker::class.java)

        const val JOB_TYPE_NAME = "portjob"
    }
}
