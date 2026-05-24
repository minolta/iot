package me.pixka.iot.run

import me.pixka.iot.o.PortJobCondition

internal object PortConditionSupport {
    fun conditionsMatch(actualPorts: Map<String, Int>, conditions: List<PortJobCondition>): Boolean =
        conditions.all { condition ->
            val actual = actualPorts.entries
                .find { it.key.equals(condition.port, ignoreCase = true) }
                ?.value
            actual != null && actual == condition.expectedValue
        }

    fun formatConditions(conditions: List<PortJobCondition>): String =
        conditions.joinToString(", ") { condition ->
            val base = "${condition.port}=${condition.expectedValue}"
            condition.config?.let { "$base|$it" } ?: base
        }
}
