package me.pixka.iot.s

import me.pixka.iot.config.DeviceHttpProperties
import org.slf4j.LoggerFactory
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import java.time.Duration

/**
 * HTTP GET to IoT devices with connect/read timeouts so job tasks do not hang forever.
 */
@Service
class DeviceHttpClient(
    private val properties: DeviceHttpProperties,
) {
    fun getBody(url: String, readTimeoutMs: Long? = null): String? {
        val readMs = resolveReadTimeout(readTimeoutMs)
        logCall(url, readMs)
        val response = client(readMs).get().uri(url).retrieve().toEntity(String::class.java)
        if (response.statusCode.value() != 200) {
            throw RuntimeException("HTTP call failed with status: ${response.statusCode.value()}")
        }
        return response.body
    }

    fun getVoid(url: String, readTimeoutMs: Long? = null) {
        val readMs = resolveReadTimeout(readTimeoutMs)
        logCall(url, readMs)
        val response = client(readMs).get().uri(url).retrieve().toBodilessEntity()
        if (response.statusCode.value() != 200) {
            throw RuntimeException("HTTP call failed with status: ${response.statusCode.value()}")
        }
    }

    /** Read timeout for /run?delay=N&wait=M — device may hold the connection until action completes. */
    fun readTimeoutForRun(delaySec: Long, waitSec: Long = 0): Long {
        val actionMs = (delaySec.coerceAtLeast(0) + waitSec.coerceAtLeast(0)) * 1000L
        if (actionMs <= 0) {
            return properties.readTimeoutMs.toLong()
        }
        return (actionMs + properties.readTimeoutMarginMs)
            .coerceIn(properties.minReadTimeoutMs.toLong(), properties.maxReadTimeoutMs.toLong())
    }

    private fun resolveReadTimeout(override: Long?): Long {
        if (override == null) {
            return properties.readTimeoutMs.toLong()
        }
        return override.coerceIn(
            properties.minReadTimeoutMs.toLong(),
            properties.maxReadTimeoutMs.toLong(),
        )
    }

    private fun client(readTimeoutMs: Long): RestClient {
        val factory = SimpleClientHttpRequestFactory()
        factory.setConnectTimeout(Duration.ofMillis(properties.connectTimeoutMs.toLong()))
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs))
        return RestClient.builder().requestFactory(factory).build()
    }

    private fun logCall(url: String, readTimeoutMs: Long) {
        logger.debug("Device HTTP GET url=$url connect=${properties.connectTimeoutMs}ms read=${readTimeoutMs}ms")
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DeviceHttpClient::class.java)
    }
}
