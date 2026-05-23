package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.SolarService
import org.slf4j.LoggerFactory
import java.util.Date

class SolarRunJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val checkTimeService: CheckTimeService,
    private val solarService: SolarService,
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
            logger.info("SolarRun job id=${job.id} name=${job.name}")

            if (!checkTimeService.checkTime(job)) {
                currentState = "skipped: outside time range"
                logger.info("SolarRun job id=${job.id} skipped - outside time range")
                return
            }

            val solarState = solarService.solarRunState()
            currentState = solarState.status?.let { "wait solar: $it" } ?: "wait solar: no check yet"

            if (!solarService.canRunSolar()) {
                finishCycle("skipped: solar cannot run")
                logger.info(
                    "SolarRun job id=${job.id} blocked - canRun=false " +
                        "statusValue=${solarState.statusValue} hlow=${solarState.hlow}",
                )
                return
            }

            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPorts.isEmpty()) {
                finishCycle("skipped: solar can run but no ports configured")
                logger.info("SolarRun job id=${job.id} canRun=true but no ports configured")
                return
            }

            currentState = solarState.status?.let { "$it | running ports" } ?: "running ports"
            JobPortSupport.runPorts(job.id, enabledPorts, portRunner, { isActive() }) { phase ->
                currentState = solarService.solarRunState().status?.let { "$it | $phase" } ?: phase
            }
            finishCycle("completed: ports executed")
            logger.info("SolarRun job id=${job.id} completed - ports executed")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            logger.warn("SolarRun job id=${job.id} interrupted")
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            logger.error("SolarRun job id=${job.id} failed: ${e.message}")
        } finally {
            running = false
        }
    }

    private fun isActive(): Boolean = running && !Thread.currentThread().isInterrupted

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(job, { phase ->
            val base = solarService.solarRunState().status
            currentState = base?.let { "$it | $phase" } ?: phase
        }) { isActive() }
        if (isActive()) {
            val base = solarService.solarRunState().status
            currentState = base?.let { "$it | $finalState" } ?: finalState
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SolarRunJobWorker::class.java)

        const val JOB_TYPE_NAME = "solar"
    }
}
