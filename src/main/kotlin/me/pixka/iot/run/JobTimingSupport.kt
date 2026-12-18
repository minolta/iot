package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.s.CheckTimeService
import java.util.concurrent.TimeUnit

internal object JobTimingSupport {
    fun runRuntimeThenWait(
        runtimeSec: Long,
        waittimeSec: Long,
        onStateChange: (String) -> Unit,
        onWaitStart: (() -> Unit)? = null,
        shouldContinue: () -> Boolean = { true },
    ) {
        if (runtimeSec > 0 && shouldContinue()) {
            onStateChange("runtime ${runtimeSec}s")
            sleepSeconds(runtimeSec, shouldContinue) { rem ->
                onStateChange("runtime ${rem}s")
            }
        }
        if (waittimeSec > 0 && shouldContinue()) {
            onWaitStart?.invoke()
            onStateChange("waittime (เหลือ ${waittimeSec}s)")
            sleepSeconds(waittimeSec, shouldContinue) { rem ->
                onStateChange("waittime (เหลือ ${rem}s)")
            }
        }
    }

    fun sleepSeconds(
        seconds: Long,
        shouldContinue: () -> Boolean,
        onTick: ((Long) -> Unit)? = null,
    ) {
        var remaining = seconds
        while (remaining > 0 && shouldContinue()) {
            TimeUnit.SECONDS.sleep(1)
            remaining--
            if (shouldContinue()) {
                onTick?.invoke(remaining)
            }
        }
    }
}


internal object JobWorkerSupport {
    fun finishCycle(
        job: Job,
        onStateChange: (String) -> Unit,
        onWaitStart: (() -> Unit)? = null,
        shouldContinue: () -> Boolean,
    ) {
        JobTimingSupport.runRuntimeThenWait(
            runtimeSec = job.runtime ?: 0L,
            waittimeSec = job.waittime ?: 0L,
            onStateChange = onStateChange,
            onWaitStart = onWaitStart,
            shouldContinue = shouldContinue,
        )
        if (shouldContinue()) {
            onStateChange("exit")
        }
    }
}

/**
 * Combines thread/running flags with schedule re-checks for long-running job phases.
 */
internal class ScheduledJobActive(
    private val job: Job,
    private val checkTimeService: CheckTimeService,
    private val isRunning: () -> Boolean,
    private val onScheduleExit: () -> Unit,
) {
    private var scheduleExitHandled = false

    fun isActive(): Boolean {
        if (!isRunning() || Thread.currentThread().isInterrupted) {
            return false
        }
        if (!checkTimeService.shouldContinueDuringRun(job)) {
            if (!scheduleExitHandled) {
                scheduleExitHandled = true
                onScheduleExit()
            }
            return false
        }
        return true
    }
}
