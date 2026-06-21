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
        val delay = deviceDelaySec(target.runtime)
        val wait = if (usePortTiming) target.waittime?.coerceAtLeast(0) ?: 0L else 0L
        val url = buildGpioRunUrl(ip, port, value, delay, wait)
        return try {
            restClient.get().uri(url).retrieve().toBodilessEntity()
            logger.info(
                "Ran GPIO port=$port value=$value on ${device.name ?: device.mac ?: ip} " +
                    "delay=${delay}s wait=${wait}s url=$url",
            )
            true
        } catch (e: Exception) {
            logger.error("Failed GPIO port $port on $ip url=$url: ${e.message}")
            false
        }
    }

    fun runDirectPort(
        ip: String,
        portKey: String,
        value: Int = 1,
        delaySec: Long = 0L,
        waitSec: Long = 0L,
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
        val url = buildDirectRunUrl(host, key, value, delaySec, waitSec)
        return try {
            restClient.get().uri(url).retrieve().toBodilessEntity()
            logger.info(
                "Ran direct port $key=$value on ${deviceLabel ?: host} " +
                    "delay=${delaySec}s wait=${waitSec}s url=$url",
            )
            true
        } catch (e: Exception) {
            logger.error("Failed direct port $key on $host url=$url: ${e.message}")
            false
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DevicePortRunner::class.java)

        /** GPIO port runtime (seconds) sent as device URL delay=. */
        fun deviceDelaySec(runtime: Long?): Long = runtime?.coerceAtLeast(0) ?: 0L

        /** GPIO URL: http://ip/run?port=D5&value=1&delay=200 — value=logic, delay=runtime */
        fun buildGpioRunUrl(ip: String, port: String, value: Int, delay: Long, wait: Long = 0L): String {
            val portName = port.trim()
            val base = "http://$ip/run?port=$portName&value=$value&delay=$delay"
            return if (wait > 0) "$base&wait=$wait" else base
        }

        /** Legacy pump URL: http://ip/run?d5=1&delay=60 */
        fun buildDirectRunUrl(ip: String, portKey: String, value: Int, delay: Long, wait: Long = 0L): String {
            val key = portKey.trim().lowercase()
            val base = "http://$ip/run?$key=$value&delay=$delay"
            return if (wait > 0) "$base&wait=$wait" else base
        }

        @Deprecated("Use buildGpioRunUrl for GPIO; buildDirectRunUrl for legacy pumps")
        fun buildRunUrl(ip: String, port: String, value: Int, delay: Long, wait: Long = 0L): String =
            buildGpioRunUrl(ip, port, value, delay, wait)
    }
}
