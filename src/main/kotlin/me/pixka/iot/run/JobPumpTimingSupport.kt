package me.pixka.iot.run

import me.pixka.iot.d.JobPump

internal object JobPumpTimingSupport {
    /** Fire all pumps at once; GPIO ports use each port's own runtime. */
    const val PUMP_DELAY_SIMULTANEOUS = -1L

    fun isSimultaneousPumpMode(description: String?, pumps: List<JobPump>): Boolean {
        if (pumps.any { isSimultaneousDelay(it.runtime) }) {
            return true
        }
        if (pumps.size > 1) {
            return true
        }
        return PortJobModeParser.isSimultaneousPorts(description)
    }

    fun isSimultaneousDelay(runtime: Long?): Boolean =
        runtime != null && runtime == PUMP_DELAY_SIMULTANEOUS

    /** True when pump delay -1: open pump instantly (delay=0) and GPIO uses each port runtime. */
    fun pumpDefersToPortRuntime(pumps: List<JobPump>): Boolean =
        pumps.any { isSimultaneousDelay(it.runtime) }

    /** Pump URL delay: -1 → 0 (instant open); otherwise use configured runtime. */
    fun deviceDelaySec(runtime: Long?): Long {
        if (isSimultaneousDelay(runtime)) {
            return 0L
        }
        return runtime?.coerceAtLeast(0) ?: 0L
    }
}
