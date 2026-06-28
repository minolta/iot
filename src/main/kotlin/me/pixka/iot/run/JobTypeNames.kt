package me.pixka.iot.run

internal object JobTypeNames {
    fun normalize(name: String?): String? =
        name?.trim()?.lowercase()?.replace(Regex("\\s+"), "")

    fun matches(name: String?, vararg accepted: String): Boolean {
        val normalized = normalize(name) ?: return false
        return accepted.any { normalize(it) == normalized }
    }

    /** Match task filter to job type, including alias groups (humidity / runhbyd1 / readhumidity). */
    fun matchesTaskFilter(taskJobType: String?, filter: String): Boolean {
        if (matches(taskJobType, filter)) {
            return true
        }
        val normalizedFilter = normalize(filter) ?: return false
        for (group in TASK_FILTER_ALIAS_GROUPS) {
            if (group.any { normalize(it) == normalizedFilter }) {
                return group.any { matches(taskJobType, it) }
            }
        }
        return false
    }

    private val TASK_FILTER_ALIAS_GROUPS = listOf(
        HumidityJobWorker.JOB_TYPE_NAMES,
        ReadPressureJobWorker.JOB_TYPE_NAMES,
        setOf(ReadHtJobWorker.JOB_TYPE_NAME, "readh/t"),
    )
}
