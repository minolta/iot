package me.pixka.iot.run

import me.pixka.iot.d.JobPort
import me.pixka.iot.s.DevicePortRunner
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicReference

internal object JobPortSupport {
    private val logger = LoggerFactory.getLogger(JobPortSupport::class.java)

    fun runPorts(
        jobId: Long,
        ports: List<JobPort>,
        portRunner: DevicePortRunner?,
        shouldContinue: () -> Boolean,
        onStateChange: (String) -> Unit,
        waitLocally: Boolean = true,
        usePortDeviceTiming: Boolean = true,
        simultaneous: Boolean = false,
        fallbackRuntime: Long? = null,
        onPortStart: ((JobPort) -> Unit)? = null,
    ) {
        if (ports.isEmpty()) return

        if (simultaneous && ports.size > 1) {
            onStateChange("running ports (multi) count=${ports.size}")
            logger.info("Job id=$jobId firing ${ports.size} GPIO port(s) in parallel")
            val failure = AtomicReference<Exception?>(null)
            val threads = ports.mapNotNull { target ->
                if (!shouldContinue()) return@mapNotNull null
                buildPortCall(jobId, target, portRunner, usePortDeviceTiming, fallbackRuntime, onStateChange)?.let { call ->
                    Thread.ofVirtual().name("job-$jobId-port-${target.port}").start {
                        try {
                            onPortStart?.invoke(target)
                            call()
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                            failure.compareAndSet(null, e)
                        } catch (e: Exception) {
                            failure.compareAndSet(null, e)
                        }
                    }
                }
            }
            threads.forEach { thread ->
                try {
                    thread.join()
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    logger.warn("Job id=$jobId GPIO parallel run interrupted")
                    return
                }
            }
            failure.get()?.let { throw it }
            return
        }

        ports.forEach { target ->
            if (!shouldContinue()) return
            target.startDelay?.takeIf { it > 0 }?.let { delaySec ->
                onStateChange("port ${target.port} start delay ${delaySec}s")
                JobTimingSupport.sleepSeconds(delaySec, shouldContinue)
            }
            if (!shouldContinue()) return
            onPortStart?.invoke(target)
            buildPortCall(jobId, target, portRunner, usePortDeviceTiming, fallbackRuntime, onStateChange)?.invoke()

            if (waitLocally) {
                val runtimeSec = if (usePortDeviceTiming) target.runtime ?: fallbackRuntime ?: 0L else 0L
                val waittimeSec = if (usePortDeviceTiming) target.waittime ?: 0L else 0L
                JobTimingSupport.runRuntimeThenWait(
                    runtimeSec = runtimeSec,
                    waittimeSec = waittimeSec,
                    onStateChange = onStateChange,
                    shouldContinue = shouldContinue,
                )
            }
        }
    }

    private fun buildPortCall(
        jobId: Long,
        target: JobPort,
        portRunner: DevicePortRunner?,
        usePortDeviceTiming: Boolean,
        fallbackRuntime: Long?,
        onStateChange: (String) -> Unit,
    ): (() -> Unit)? {
        val ip = target.device?.ip?.trim()?.takeIf { it.isNotEmpty() }?.let { DevicePortRunner.normalizeHost(it) }.orEmpty()
        if (target.port.isNullOrBlank()) {
            logger.warn("Job id=$jobId skip port id=${target.id}: missing port name")
            return null
        }
        val delay = DevicePortRunner.deviceDelaySec(target.runtime, fallbackRuntime)
        return {
            onStateChange(
                "port ${target.port}=${target.resolveValue()} dev#=${target.device_id} ip=$ip " +
                    "on ${target.device?.name ?: target.device_id}",
            )
            val url = if (ip.isNotEmpty()) {
                DevicePortRunner.buildGpioRunUrl(
                    ip,
                    target.port!!,
                    target.resolveValue(),
                    delay,
                    if (usePortDeviceTiming) target.waittime?.coerceAtLeast(0) ?: 0L else 0L,
                )
            } else {
                "missing-ip"
            }
            logger.info(
                "Job id=$jobId GPIO url=$url port=${target.port} value=${target.resolveValue()} " +
                    "logic=${target.logic} dev#=${target.device_id} device=${target.device?.name ?: target.device_id}",
            )
            if (portRunner != null && ip.isNotEmpty()) {
                portRunner.runPort(target, usePortDeviceTiming, fallbackRuntime)
            }
        }
    }
}
