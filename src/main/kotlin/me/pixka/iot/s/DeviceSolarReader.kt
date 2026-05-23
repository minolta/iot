package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.o.SolarReadingResult
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.math.BigDecimal

@Service
class DeviceSolarReader {
    private val restClient = RestClient.create()
    private val jsonMapper = JsonMapper.builder().findAndAddModules().build()

    fun readSolar(device: Device, path: String = "/"): SolarReadingResult {
        val ip = device.ip?.trim()?.takeIf { it.isNotEmpty() }
            ?: return SolarReadingResult(success = false, error = "Device ip is missing")

        val readPath = path.trim().takeIf { it.isNotEmpty() } ?: "/"
        val url = "http://$ip$readPath"

        return try {
            val raw = restClient.get().uri(url).retrieve().body(String::class.java)
                ?: return SolarReadingResult(success = false, error = "Empty response from $url")
            val node = jsonMapper.readTree(raw)
            val epp = decimal(node, "epp")
            val epn = decimal(node, "epn")
            val ia = decimal(node, "ia")
            val ua = decimal(node, "ua")
            if (epp == null || epn == null) {
                return SolarReadingResult(
                    success = false,
                    epp = epp,
                    epn = epn,
                    ia = ia,
                    ua = ua,
                    raw = raw,
                    error = "Missing epp or epn in response from $url",
                )
            }
            SolarReadingResult(success = true, epp = epp, epn = epn, ia = ia, ua = ua, raw = raw)
        } catch (e: Exception) {
            logger.error("Failed reading solar data from $url: ${e.message}")
            SolarReadingResult(success = false, error = e.message ?: "Read failed")
        }
    }

    private fun decimal(node: JsonNode, field: String): BigDecimal? {
        if (!node.has(field) || node.get(field).isNull) {
            return null
        }
        return node.get(field).decimalValue()
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DeviceSolarReader::class.java)
    }
}
