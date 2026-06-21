package me.pixka.iot.run

import me.pixka.iot.d.JobPump
import me.pixka.iot.s.DevicePortRunner
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicReference

internal object JobPumpSupport {
    private val logger = LoggerFactory.getLogger(JobPumpSupport::class.java)

    fun runPumps(
        jobId: Long,
        pumps: List<JobPump>,
        portRunner: DevicePortRunner?,
        shouldContinue: () -> Boolean,
        simultaneous: Boolean = false,
        onStateChange: (String) -> Unit,
    ) {
        if (pumps.isEmpty()) return

        if (simultaneous || pumps.size > 1) {
            onStateChange("running pumps (multi) count=${pumps.size}")
            logger.info("Job id=$jobId firing ${pumps.size} pump(s) in parallel simultaneous=$simultaneous")
            val failure = AtomicReference<Exception?>(null)
            val threads = pumps.mapNotNull { target ->
                if (!shouldContinue()) return@mapNotNull null
                buildPumpCall(jobId, target, portRunner, simultaneous, onStateChange)?.let { call ->
                    Thread.ofVirtual().name("job-$jobId-pump-${target.port}").start {
                        try {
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
                    logger.warn("Job id=$jobId pump parallel run interrupted")
                    return
                }
            }
            failure.get()?.let { throw it }
            return
        }

        pumps.forEach { target ->
            if (!shouldContinue()) return
            buildPumpCall(jobId, target, portRunner, simultaneous, onStateChange)?.invoke()
        }
    }

    private fun buildPumpCall(
        jobId: Long,
        target: JobPump,
        portRunner: DevicePortRunner?,
        simultaneous: Boolean,
        onStateChange: (String) -> Unit,
    ): (() -> Unit)? {
        val ip = target.device?.ip?.trim().orEmpty()
        val portKey = target.port?.trim()?.lowercase().orEmpty()
        if (portKey.isEmpty()) {
            logger.warn("Job id=$jobId skip pump id=${target.id}: missing port key")
            return null
        }
        val value = target.resolveValue()
        val delaySec = JobPumpTimingSupport.deviceDelaySec(target.runtime, simultaneous)
        return {
            onStateChange("pump $portKey=$value dev#${target.device_id} ip=$ip delay=${delaySec}s")
            logger.info(
                "Job id=$jobId pump $portKey=$value dev#${target.device_id} ip=$ip " +
                    "device=${target.device?.name ?: target.device_id} " +
                    "configuredRuntime=${target.runtime}s delay=${delaySec}s simultaneous=$simultaneous",
            )
            if (portRunner != null && ip.isNotEmpty()) {
                portRunner.runDirectPort(
                    ip = ip,
                    portKey = portKey,
                    value = value,
                    delaySec = delaySec,
                    deviceLabel = target.device?.name ?: target.device?.mac ?: ip,
                )
            }
        }
    }
}
