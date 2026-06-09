package me.pixka.iot.s

import me.pixka.iot.d.JobPort
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient

@Service
class DevicePortRunner {
    private val restClient = RestClient.create()

    fun runPort(target: JobPort, usePortTiming: Boolean = true): Boolean {
        val device = target.device
        val ip = device?.ip?.trim()?.takeIf { it.isNotEmpty() }
        val port = target.port?.trim()?.takeIf { it.isNotEmpty() }
        if (ip == null || port == null) {
            logger.warn("Skip port run id=${target.id}: missing device ip or port name")
            return false
        }

        val value = target.resolveValue()
        val delay = if (usePortTiming) target.runtime ?: 0L else 0L
        val wait = if (usePortTiming) target.waittime ?: 0L else 0L
        val url = buildRunUrl(ip, port, value, delay, wait)

        return try {
            restClient.get().uri(url).retrieve().toBodilessEntity()
            logger.info(
                "Ran port $port=$value on ${device.name ?: device.mac ?: ip} " +
                    "runtime=${delay}s wait=${wait}s timing=${if (usePortTiming) "port" else "job"}",
            )
            true
        } catch (e: Exception) {
            logger.error("Failed port $port on $ip: ${e.message}")
            false
        }
    }

    fun runDirectPort(
        ip: String,
        portKey: String,
        value: Int = 1,
        delaySec: Long = 0L,
        deviceLabel: String? = null,
    ): Boolean {
        val host = ip.trim()
        if (host.isEmpty()) {
            logger.warn("Skip direct port run: missing device ip")
            return false
        }
        val key = portKey.trim().lowercase()
        if (key.isEmpty()) {
            logger.warn("Skip direct port run on $host: missing port key")
            return false
        }
        val url = buildDirectRunUrl(host, key, value, delaySec)
        return try {
            restClient.get().uri(url).retrieve().toBodilessEntity()
            logger.info(
                "Ran direct port $key=$value on ${deviceLabel ?: host} delay=${delaySec}s url=$url",
            )
            true
        } catch (e: Exception) {
            logger.error("Failed direct port $key on $host: ${e.message}")
            false
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DevicePortRunner::class.java)

        fun buildRunUrl(ip: String, port: String, value: Int, delay: Long, wait: Long = 0L): String {
            val base = "http://$ip/run?value=$value&delay=$delay&port=$port"
            return if (wait > 0) "$base&wait=$wait" else base
        }

        /** Legacy device URL: http://ip/run?d5=1&delay=60 */
        fun buildDirectRunUrl(ip: String, portKey: String, value: Int, delay: Long): String =
            "http://$ip/run?$portKey=$value&delay=$delay"
    }
}
