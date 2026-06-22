package me.pixka.iot.run

import me.pixka.iot.o.PortJobCondition

internal object PortJobModeParser {
    private val modeToken = Regex("""(?i)(?<![\w])(multi|sametime)(?![\w])""")

    /** Fire all GPIO ports at once, then wait on job runtime/waittime (not per-port). */
    fun isSimultaneousPorts(description: String?, conditions: List<PortJobCondition> = emptyList()): Boolean {
        if (conditions.any { isSimultaneousConfig(it.config) }) {
            return true
        }
        if (description.isNullOrBlank()) {
            return false
        }
        return modeToken.containsMatchIn(description)
    }

    /**
     * Effective GPIO run mode. Multiple ports always open one-by-one with each port's runtime/waittime.
     */
    fun isSimultaneousPortsForRun(
        description: String?,
        portCount: Int,
        conditions: List<PortJobCondition> = emptyList(),
    ): Boolean {
        if (portCount > 1) {
            return false
        }
        return isSimultaneousPorts(description, conditions)
    }

    private fun isSimultaneousConfig(config: String?): Boolean {
        val key = config?.trim()?.lowercase() ?: return false
        return key == "multi" || key == "sametime"
    }
}
