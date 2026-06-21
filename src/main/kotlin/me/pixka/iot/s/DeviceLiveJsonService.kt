package me.pixka.iot.s



import me.pixka.iot.r.DeviceRepository

import org.slf4j.LoggerFactory

import org.springframework.http.HttpStatus

import org.springframework.stereotype.Service

import org.springframework.web.client.RestClient

import org.springframework.web.server.ResponseStatusException

import tools.jackson.databind.json.JsonMapper



@Service

class DeviceLiveJsonService(

    private val deviceRepository: DeviceRepository,

) {

    private val restClient = RestClient.create()

    private val jsonMapper = JsonMapper.builder().findAndAddModules().build()



    fun fetchLiveJson(deviceId: Long): Map<String, Any?> {

        val device = requireDevice(deviceId)

        val url = buildDeviceJsonUrl(requireIp(device))

        return try {

            val raw = restClient.get().uri(url).retrieve().body(String::class.java)

                ?: throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Empty response from device")

            parseObjectJson(raw, url)

        } catch (e: ResponseStatusException) {

            throw e

        } catch (e: Exception) {

            logger.warn("Failed reading live JSON from {}: {}", url, e.message)

            throw ResponseStatusException(

                HttpStatus.BAD_GATEWAY,

                "Device unreachable (check IP / network)",

            )

        }

    }



    fun restart(deviceId: Long): String {

        val device = requireDevice(deviceId)

        val url = buildDeviceRestartUrl(requireIp(device))

        return try {

            val body = restClient.get().uri(url).retrieve().body(String::class.java)?.trim().orEmpty()

            body.ifBlank { "Restart requested" }

        } catch (e: ResponseStatusException) {

            throw e

        } catch (e: Exception) {

            logger.warn("Failed restart request to {}: {}", url, e.message)

            throw ResponseStatusException(

                HttpStatus.BAD_GATEWAY,

                "Device unreachable (check IP / network)",

            )

        }

    }



    private fun requireDevice(deviceId: Long) =

        deviceRepository.findById(deviceId).orElse(null)

            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found")



    private fun requireIp(device: me.pixka.iot.d.Device): String =

        device.ip?.trim()?.takeIf { it.isNotEmpty() }

            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "No IP configured")



    private fun parseObjectJson(raw: String, url: String): Map<String, Any?> {

        val node = jsonMapper.readTree(raw)

        if (!node.isObject) {

            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid JSON from device at $url")

        }

        @Suppress("UNCHECKED_CAST")

        return jsonMapper.convertValue(node, Map::class.java) as Map<String, Any?>

    }



    private fun buildDeviceJsonUrl(ip: String): String {

        val trimmed = ip.trim()

        if (trimmed.startsWith("http://", ignoreCase = true) ||

            trimmed.startsWith("https://", ignoreCase = true)

        ) {

            return trimmed

        }

        return "http://$trimmed/"

    }



    private fun buildDeviceRestartUrl(ip: String): String {

        val trimmed = ip.trim().trimEnd('/')

        val base = if (trimmed.startsWith("http://", ignoreCase = true) ||

            trimmed.startsWith("https://", ignoreCase = true)

        ) {

            trimmed

        } else {

            "http://$trimmed"

        }

        return "$base/restart"

    }



    companion object {

        private val logger = LoggerFactory.getLogger(DeviceLiveJsonService::class.java)

    }

}


