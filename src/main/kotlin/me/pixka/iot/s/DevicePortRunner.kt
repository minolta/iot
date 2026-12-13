package me.pixka.iot.s

import me.pixka.iot.d.JobPort
import me.pixka.iot.o.GpioRunResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class DevicePortRunner(
    private val deviceHttp: DeviceHttpClient,
) {

    fun runPort(
        target: JobPort,
        usePortTiming: Boolean = true,
        fallbackRuntime: Long? = null,
    ): Boolean {
        val device = target.device
        val ip = device?.ip?.trim()?.takeIf { it.isNotEmpty() }?.let { normalizeHost(it) }
        val port = target.port?.trim()?.takeIf { it.isNotEmpty() }
        if (ip == null || port == null) {
            logger.warn("Skip port run id=${target.id}: missing device ip or port name")
            return false
        }

        val value = target.resolveValue()
        val delay = deviceDelaySec(target.runtime, fallbackRuntime)
        val wait = if (usePortTiming) target.waittime?.coerceAtLeast(0) ?: 0L else 0L
        val url = buildGpioRunUrl(ip, port, value, delay, wait)
        val timeoutMs = deviceHttp.readTimeoutForRun(delay, wait)
        return try {
            deviceHttp.getVoid(url, timeoutMs)
            logger.info(
                "Ran GPIO port=$port value=$value on ${device.name ?: device.mac ?: ip} " +
                    "delay=${delay}s wait=${wait}s url=$url",
            )
            true
        } catch (e: Exception) {
            logger.error("Failed GPIO port $port on $ip url=$url: ${e.message}")
            throw RuntimeException("Failed GPIO port $port on $ip url=$url: ${e.message}", e)
        }
    }

    fun runGpioCall(
        ip: String,
        port: String,
        value: Int = 1,
        delay: Long = 0,
        wait: Long = 0,
        deviceLabel: String? = null,
    ): GpioRunResponse {
        val host = normalizeHost(ip)
        val portName = normalizeGpioPort(port)
        if (host.isEmpty()) {
            return GpioRunResponse(ok = false, url = "", message = "Device IP is missing")
        }
        if (portName.isEmpty()) {
            return GpioRunResponse(ok = false, url = "", message = "GPIO port is required")
        }
        val safeValue = if (value != 0) 1 else 0
        val safeDelay = delay.coerceAtLeast(0)
        val safeWait = wait.coerceAtLeast(0)
        val url = buildGpioRunUrl(host, portName, safeValue, safeDelay, safeWait)
        val timeoutMs = deviceHttp.readTimeoutForRun(safeDelay, safeWait)
        return try {
            deviceHttp.getVoid(url, timeoutMs)
            logger.info(
                "Manual GPIO port=$portName value=$safeValue on ${deviceLabel ?: host} " +
                    "delay=${safeDelay}s wait=${safeWait}s url=$url",
            )
            GpioRunResponse(ok = true, url = url)
        } catch (e: Exception) {
            logger.error("Manual GPIO failed port=$portName on $host url=$url: ${e.message}")
            GpioRunResponse(ok = false, url = url, message = e.message ?: "Device call failed")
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
        val host = normalizeHost(ip)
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
        val timeoutMs = deviceHttp.readTimeoutForRun(delaySec, waitSec)
        return try {
            deviceHttp.getVoid(url, timeoutMs)
            logger.info(
                "Ran direct port $key=$value on ${deviceLabel ?: host} " +
                    "delay=${delaySec}s wait=${waitSec}s url=$url",
            )
            true
        } catch (e: Exception) {
            logger.error("Failed direct port $key on $host url=$url: ${e.message}")
            throw RuntimeException("Failed direct port $key on $host url=$url: ${e.message}", e)
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DevicePortRunner::class.java)

        /** GPIO port runtime (seconds) sent as device URL delay=. */
        fun deviceDelaySec(runtime: Long?, fallbackRuntime: Long? = null): Long {
            val configured = runtime ?: fallbackRuntime
            return configured?.coerceAtLeast(0) ?: 0L
        }

        fun normalizeHost(ip: String): String =
            ip.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .trimEnd('/')

        fun normalizeGpioPort(port: String): String = port.trim().uppercase()

        /** GPIO URL: http://ip/run?port=D8&value=1&delay=200 */
        fun buildGpioRunUrl(ip: String, port: String, value: Int, delay: Long, wait: Long = 0L): String {
            val host = normalizeHost(ip)
            val portName = normalizeGpioPort(port)
            val base = "http://$host/run?port=$portName&value=$value&delay=$delay"
            return if (wait > 0) "$base&wait=$wait" else base
        }

        /** Legacy pump URL: http://ip/run?d5=1&delay=60 */
        fun buildDirectRunUrl(ip: String, portKey: String, value: Int, delay: Long, wait: Long = 0L): String {
            val host = normalizeHost(ip)
            val key = portKey.trim().lowercase()
            val base = "http://$host/run?$key=$value&delay=$delay"
            return if (wait > 0) "$base&wait=$wait" else base
        }

        @Deprecated("Use buildGpioRunUrl for GPIO; buildDirectRunUrl for legacy pumps")
        fun buildRunUrl(ip: String, port: String, value: Int, delay: Long, wait: Long = 0L): String =
            buildGpioRunUrl(ip, port, value, delay, wait)
    }
}
