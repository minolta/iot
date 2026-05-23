package me.pixka.iot.run

import me.pixka.iot.d.Job
import java.util.concurrent.TimeUnit

internal object JobTimingSupport {
    fun runRuntimeThenWait(
        runtimeSec: Long,
        waittimeSec: Long,
        onStateChange: (String) -> Unit,
        shouldContinue: () -> Boolean = { true },
    ) {
        if (runtimeSec > 0 && shouldContinue()) {
            onStateChange("runtime ${runtimeSec}s")
            sleepSeconds(runtimeSec, shouldContinue)
        }
        if (waittimeSec > 0 && shouldContinue()) {
            onStateChange("waittime ${waittimeSec}s")
            sleepSeconds(waittimeSec, shouldContinue)
        }
    }

    private fun sleepSeconds(seconds: Long, shouldContinue: () -> Boolean) {
        var remaining = seconds
        while (remaining > 0 && shouldContinue()) {
            TimeUnit.SECONDS.sleep(1)
            remaining--
        }
    }
}

internal object JobWorkerSupport {
    fun finishCycle(
        job: Job,
        onStateChange: (String) -> Unit,
        shouldContinue: () -> Boolean,
    ) {
        JobTimingSupport.runRuntimeThenWait(
            runtimeSec = job.runtime ?: 0L,
            waittimeSec = job.waittime ?: 0L,
            onStateChange = onStateChange,
            shouldContinue = shouldContinue,
        )
        if (shouldContinue()) {
            onStateChange("exit")
        }
    }
}
