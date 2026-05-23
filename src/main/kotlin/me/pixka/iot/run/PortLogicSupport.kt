package me.pixka.iot.run

import tools.jackson.databind.JsonNode

internal object PortLogicSupport {
    fun parseExpectedValue(logic: String?): Int? {
        val normalized = logic?.trim()?.lowercase() ?: return null
        if (normalized.contains("high") || normalized == "1" || normalized == "true" || normalized == "on") {
            return 1
        }
        if (normalized.contains("low") || normalized == "0" || normalized == "false" || normalized == "off") {
            return 0
        }
        return normalized.toIntOrNull()?.let { if (it != 0) 1 else 0 }
    }

    fun normalizePortValue(node: JsonNode): Int? {
        if (node.isBoolean) {
            return if (node.booleanValue()) 1 else 0
        }
        if (node.isNumber) {
            return if (node.intValue() != 0) 1 else 0
        }
        return parseExpectedValue(node.stringValue())
    }
}
