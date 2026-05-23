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

    fun readPortStatus(device: Device, path: String = "/"): PortStatusResult {
        val ip = device.ip?.trim()?.takeIf { it.isNotEmpty() }
            ?: return PortStatusResult(success = false, error = "Device ip is missing")

        val readPath = path.trim().takeIf { it.isNotEmpty() } ?: "/"
        val url = "http://$ip$readPath"

        return try {
            val raw = restClient.get().uri(url).retrieve().body(String::class.java)
                ?: return PortStatusResult(success = false, error = "Empty response from $url")
            val node = jsonMapper.readTree(raw)
            val ports = parsePortFields(node)
            PortStatusResult(success = true, ports = ports, raw = raw)
        } catch (e: Exception) {
            logger.error("Failed reading port status from $url: ${e.message}")
            PortStatusResult(success = false, error = e.message ?: "Read failed")
        }
    }

    private fun parsePortFields(node: JsonNode): Map<String, Int> {
        val ports = mutableMapOf<String, Int>()
        node.properties().forEach { (field, value) ->
            if (PORT_FIELD_PATTERN.matches(field) && !value.isNull) {
                PortLogicSupport.normalizePortValue(value)?.let { ports[field.uppercase()] = it }
            }
        }
        return ports
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DevicePortStatusReader::class.java)
        private val PORT_FIELD_PATTERN = Regex("""(?i)^D\d+$""")
    }
}
