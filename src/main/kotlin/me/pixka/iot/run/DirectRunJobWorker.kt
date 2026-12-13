package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobPump
import me.pixka.iot.d.JobSensor
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DeviceSensorReader
import me.pixka.iot.s.JobLogService
import org.slf4j.LoggerFactory
import java.util.Date

/**
 * Manual run from UI — skips schedule, range checks, port-match, and solar gates.
 * Executes configured pumps, GPIO ports, and optional sensor reads.
 */
class DirectRunJobWorker(
    private val job: Job,
    private val ports: List<JobPort> = emptyList(),
    private val pumps: List<JobPump> = emptyList(),
    private val sensors: List<JobSensor> = emptyList(),
    private val portRunner: DevicePortRunner,
    private val sensorReader: DeviceSensorReader?,
    private val jobLogService: JobLogService,
) : JobRunInterface {
    private var running = false
    private var startTime: Date? = null
    private var currentState: String? = null
    private val jobLog = JobRunLogger(job, jobLogService, logger)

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
            currentState = "direct run started"
            jobLog.info("Direct run job id=${job.id} name=${job.name} type=${job.jobtype?.name}", currentState)

            readSensorsIfConfigured()

            val enabledPumps = pumps.filter { it.enable != false }
            val staticPumps = enabledPumps.filter { it.runtime != -1L }
            if (staticPumps.isNotEmpty()) {
                val pumpSimultaneous = JobPumpTimingSupport.isSimultaneousPumpMode(job.description, staticPumps)
                currentState = if (pumpSimultaneous) "direct run pumps (multi)" else "direct run pumps"
                jobLog.info("Direct run job id=${job.id} running ${staticPumps.size} pump(s)", currentState)
                JobPumpSupport.runPumps(
                    jobId = job.id,
                    pumps = staticPumps,
                    portRunner = portRunner,
                    shouldContinue = { isActive() },
                    simultaneous = pumpSimultaneous,
                    onStateChange = { phase ->
                        currentState = phase
                        jobLog.info("Direct run job id=${job.id} pump $phase", phase)
                    },
                    ports = ports,
                )
            }

            val enabledPorts = ports.filter { it.enable != false }
            if (enabledPorts.isEmpty() && enabledPumps.isEmpty()) {
                finishCycle("direct run completed: no pumps or ports configured")
                jobLog.info("Direct run job id=${job.id} finished - nothing to run", currentState)
                return
            }

            if (enabledPorts.isNotEmpty()) {
                runGpioPorts(enabledPorts)
            }

            finishCycle("direct run completed")
            jobLog.info("Direct run job id=${job.id} completed", currentState)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            currentState = "interrupted"
            jobLog.warn("Direct run job id=${job.id} interrupted", currentState)
        } catch (e: Exception) {
            currentState = "error: ${e.message}"
            jobLog.error("Direct run job id=${job.id} failed: ${e.message}", currentState)
        } finally {
            running = false
        }
    }

    private fun readSensorsIfConfigured() {
        val enabledSensors = sensors.filter { it.enable != false }
        if (enabledSensors.isEmpty() || sensorReader == null) {
            return
        }
        enabledSensors.forEach { target ->
            if (!isActive()) return
            val label = target.name ?: target.device?.name ?: target.device_id?.toString() ?: "sensor"
            currentState = "direct run read sensor $label"
            jobLog.info("Direct run job id=${job.id} reading sensor $label", currentState)
            val result = sensorReader.readSensor(target)
            if (result.success) {
                jobLog.info(
                    "Direct run job id=${job.id} sensor $label h=${result.h} t=${result.t} v=${result.v} psi=${result.psi}",
                    currentState,
                )
            } else {
                jobLog.warn("Direct run job id=${job.id} sensor $label failed: ${result.error}", currentState)
            }
        }
    }

    private fun runGpioPorts(enabledPorts: List<JobPort>) {
        val enabledPumps = pumps.filter { it.enable != false }
        val pumpDefersToPortRuntime = JobPumpTimingSupport.pumpDefersToPortRuntime(enabledPumps)
        val portSimultaneous =
            PortJobModeParser.isSimultaneousPortsForRun(job.description, enabledPorts.size) &&
            !pumpDefersToPortRuntime
        currentState = if (portSimultaneous) "direct run ports (multi)" else "direct run ports"
        jobLog.info(
            "Direct run job id=${job.id} running ${enabledPorts.size} GPIO port(s) simultaneous=$portSimultaneous",
            currentState,
        )
        enabledPorts.forEach { port -> logGpioTarget(port, portSimultaneous) }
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
                jobLog.info("Direct run job id=${job.id} GPIO $phase", phase)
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
                    JobPumpSupport.runPumps(
                        jobId = job.id,
                        pumps = tempPumps,
                        portRunner = portRunner,
                        shouldContinue = { isActive() },
                        simultaneous = false,
                        onStateChange = { phase ->
                            jobLog.info("Direct run job id=${job.id} pump $phase", phase)
                        }
                    )
                }
            }
        )
    }

    private fun logGpioTarget(port: JobPort, simultaneous: Boolean) {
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
            "Direct run job id=${job.id} GPIO target port=$portName=$value " +
                "dev#${port.device_id} device=${port.device?.name ?: "?"} ip=$ip url=$url",
            state,
        )
    }

    private fun isActive(): Boolean = running && !Thread.currentThread().isInterrupted

    private fun finishCycle(finalState: String) {
        JobWorkerSupport.finishCycle(job, { phase ->
            currentState = phase
            jobLog.info("Direct run job id=${job.id} $phase", phase)
        }) { isActive() }
        if (isActive()) {
            currentState = finalState
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DirectRunJobWorker::class.java)
    }
}
