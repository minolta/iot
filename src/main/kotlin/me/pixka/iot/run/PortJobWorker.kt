package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.o.PortJobCondition
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import org.slf4j.LoggerFactory
import java.util.Date

class PortJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val portStatusReader: DevicePortStatusReader,
    private val portRunner: DevicePortRunner? = null,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null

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
                currentState = "skipped: outside time range"
                logger.info("PortJob id=${job.id} skipped - outside time range")
                return
            }

            val conditions = PortJobConditionParser.parse(job.description)
            if (conditions.isEmpty()) {
                currentState = "skipped: no port conditions in description"
                logger.warn(
                    "PortJob id=${job.id} skipped - description must contain conditions like port,D6,0 or port,D6,0|PALAlle",
                )
                return
            }

            val device = job.device
            if (device == null) {
                currentState = "error: job device missing"
                logger.error("PortJob id=${job.id} failed - job device not configured")
                return
            }

            currentState = "read port status ${device.name ?: device.ip}"
            val status = portStatusReader.readPortStatus(device)
            if (!status.success) {
                currentState = "error: ${status.error}"
                logger.warn("PortJob id=${job.id} failed reading port status: ${status.error}")
                return
            }

            val matched = conditionsMatch(status.ports, conditions)
            if (!matched) {
                finishCycle("completed: port conditions not matched, ports skipped")
                logger.info(
                    "PortJob id=${job.id} port conditions not matched - expected=${formatConditions(conditions)} " +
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

            currentState = "running ports"
            JobPortSupport.runPorts(job.id, enabledPorts, portRunner, { isActive() }) { currentState = it }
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

    private fun isActive(): Boolean = running && !Thread.currentThread().isInterrupted

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(job, { currentState = it }) { isActive() }
        if (isActive()) {
            currentState = finalState
        }
    }

    private fun conditionsMatch(actualPorts: Map<String, Int>, conditions: List<PortJobCondition>): Boolean =
        conditions.all { condition ->
            val actual = actualPorts[condition.port.uppercase()]
            actual != null && actual == condition.expectedValue
        }

    private fun formatConditions(conditions: List<PortJobCondition>): String =
        conditions.joinToString(", ") { condition ->
            val base = "${condition.port}=${condition.expectedValue}"
            condition.config?.let { "$base|$it" } ?: base
        }

    companion object {
        private val logger = LoggerFactory.getLogger(PortJobWorker::class.java)

        const val JOB_TYPE_NAME = "portjob"
    }
}
