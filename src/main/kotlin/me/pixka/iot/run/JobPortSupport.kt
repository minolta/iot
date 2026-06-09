package me.pixka.iot.run

import me.pixka.iot.d.JobPort
import me.pixka.iot.s.DevicePortRunner
import org.slf4j.LoggerFactory

internal object JobPortSupport {
    private val logger = LoggerFactory.getLogger(JobPortSupport::class.java)

    fun runPorts(
        jobId: Long,
        ports: List<JobPort>,
        portRunner: DevicePortRunner?,
        shouldContinue: () -> Boolean,
        waitLocally: Boolean = true,
        usePortDeviceTiming: Boolean = true,
        onStateChange: (String) -> Unit,
    ) {
        ports.forEach { target ->
            if (!shouldContinue()) return
            onStateChange("port ${target.port}=${target.resolveValue()} dev#${target.device_id} ip=${target.device?.ip} on ${target.device?.name ?: target.device_id}")
            logger.info(
                "Job id=$jobId set ${target.port}=${target.resolveValue()} " +
                    "logic=${target.logic} dev#${target.device_id} ip=${target.device?.ip} " +
                    "device=${target.device?.name ?: target.device_id} " +
                    "runtime=${if (usePortDeviceTiming) target.runtime ?: 0L else 0L}s " +
                    "waittime=${if (usePortDeviceTiming) target.waittime ?: 0L else 0L}s " +
                    "waitLocally=$waitLocally",
            )

            val runtimeSec = if (usePortDeviceTiming) target.runtime ?: 0L else 0L
            val waittimeSec = if (usePortDeviceTiming) target.waittime ?: 0L else 0L
            if (portRunner != null && !target.device?.ip.isNullOrBlank()) {
                portRunner.runPort(target, usePortDeviceTiming)
            }
            if (waitLocally) {
                JobTimingSupport.runRuntimeThenWait(runtimeSec, waittimeSec, onStateChange, shouldContinue)
            }
        }
    }
}
