package me.pixka.iot.s

import me.pixka.iot.d.JobPort
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient

@Service
class DevicePortRunner {
    private val restClient = RestClient.create()

    fun runPort(target: JobPort): Boolean {
        val device = target.device
        val ip = device?.ip?.trim()?.takeIf { it.isNotEmpty() }
        val port = target.port?.trim()?.takeIf { it.isNotEmpty() }
        if (ip == null || port == null) {
            logger.warn("Skip port run id=${target.id}: missing device ip or port name")
            return false
        }

        val value = target.resolveValue()
        val delay = target.runtime ?: 0L
        val wait = target.waittime ?: 0L
        val url = buildRunUrl(ip, port, value, delay, wait)

        return try {
            restClient.get().uri(url).retrieve().toBodilessEntity()
            logger.info(
                "Ran port $port=$value on ${device.name ?: device.mac ?: ip} " +
                    "runtime=${delay}s wait=${wait}s",
            )
            true
        } catch (e: Exception) {
            logger.error("Failed port $port on $ip: ${e.message}")
            false
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DevicePortRunner::class.java)

        fun buildRunUrl(ip: String, port: String, value: Int, delay: Long, wait: Long = 0L): String {
            val base = "http://$ip/run?value=$value&delay=$delay&port=$port"
            return if (wait > 0) "$base&wait=$wait" else base
        }
    }
}
