package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.o.PortStatusResult
import me.pixka.iot.run.PortLogicSupport
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

@Service
class DevicePortStatusReader {
    private val restClient = RestClient.create()
    private val jsonMapper = JsonMapper.builder().findAndAddModules().build()

    fun readPortStatus(device: Device, path: String = "/"): PortStatusResult =
        readPortStatus(device, path, emptySet())

    fun readPortStatus(device: Device, path: String, fieldNames: Set<String>): PortStatusResult {
        val ip = device.ip?.trim()?.takeIf { it.isNotEmpty() }
            ?: return PortStatusResult(success = false, error = "Device ip is missing")

        val readPath = path.trim().takeIf { it.isNotEmpty() } ?: "/"
        val url = buildUrl(ip, readPath)

        return try {
            logger.info(
                "Reading port status url=$url fields=${if (fieldNames.isEmpty()) "all D*" else fieldNames.joinToString(",")}",
            )
            val raw = restClient.get().uri(url).retrieve().body(String::class.java)
                ?: return PortStatusResult(success = false, error = "Empty response from $url")
            val node = jsonMapper.readTree(raw)
            val ports = if (fieldNames.isEmpty()) {
                parsePortFields(node)
            } else {
                parseRequestedFields(node, fieldNames)
            }
            logger.info("Port status read url=$url result=$ports")
            PortStatusResult(success = true, ports = ports, raw = raw)
        } catch (e: Exception) {
            logger.error("Failed reading port status from $url: ${e.message}")
            PortStatusResult(success = false, error = e.message ?: "Read failed")
        }
    }

    private fun buildUrl(ip: String, readPath: String): String = "http://$ip$readPath"

    private fun parsePortFields(node: JsonNode): Map<String, Int> {
        val ports = mutableMapOf<String, Int>()
        node.properties().forEach { (field, value) ->
            if (PORT_FIELD_PATTERN.matches(field) && !value.isNull) {
                PortLogicSupport.normalizePortValue(value)?.let { ports[field] = it }
            }
        }
        return ports
    }

    private fun parseRequestedFields(node: JsonNode, fieldNames: Set<String>): Map<String, Int> {
        val ports = mutableMapOf<String, Int>()
        fieldNames.forEach { name ->
            val property = node.properties().find { it.key.equals(name, ignoreCase = true) } ?: return@forEach
            if (property.value.isNull) return@forEach
            PortLogicSupport.normalizePortValue(property.value)?.let { ports[property.key] = it }
        }
        return ports
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DevicePortStatusReader::class.java)
        private val PORT_FIELD_PATTERN = Regex("""(?i)^D\d+$""")
    }
}
