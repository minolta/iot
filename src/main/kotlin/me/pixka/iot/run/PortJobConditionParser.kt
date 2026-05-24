package me.pixka.iot.run

import me.pixka.iot.o.PortJobCondition

internal object PortJobConditionParser {
    /** port,D6,0 or port,fastport,0 */
    private val portPattern = Regex("""(?i)port\s*,\s*([A-Za-z]\w*)\s*,\s*([^|\n;]+)(?:\s*\|\s*([^\n;]+))?""")
    /** Legacy: D6,0 or D6,0|PALAlle */
    private val commaPattern = Regex("""(?i)(D\d+)\s*,\s*([^|\n;]+)(?:\s*\|\s*([^\n;]+))?""")
    /** Legacy: D6|0 or D6:low */
    private val legacyPattern = Regex("""(?i)(D\d+)\s*[|:]\s*([^,\n;]+)""")

    fun parse(description: String?): List<PortJobCondition> {
        if (description.isNullOrBlank()) {
            return emptyList()
        }

        val fromPort = portPattern.findAll(description)
            .mapNotNull { match -> toCondition(match.groupValues[1], match.groupValues[2], match.groupValues[3]) }
            .toList()
        if (fromPort.isNotEmpty()) {
            return fromPort
        }

        val fromComma = commaPattern.findAll(description)
            .mapNotNull { match -> toCondition(match.groupValues[1], match.groupValues[2], match.groupValues[3]) }
            .toList()
        if (fromComma.isNotEmpty()) {
            return fromComma
        }

        return legacyPattern.findAll(description)
            .mapNotNull { match -> toCondition(match.groupValues[1], match.groupValues[2], null) }
            .toList()
    }

    private fun toCondition(portRaw: String, logicRaw: String, configRaw: String?): PortJobCondition? {
        val expectedValue = PortLogicSupport.parseExpectedValue(logicRaw.trim()) ?: return null
        val config = configRaw?.trim()?.takeIf { it.isNotEmpty() }
        return PortJobCondition(
            port = portRaw.trim(),
            expectedValue = expectedValue,
            config = config,
        )
    }
}
