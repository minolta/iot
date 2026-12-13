package me.pixka.iot.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "iot.device-http")
data class DeviceHttpProperties(
    /** TCP connect timeout for http://device calls. */
    val connectTimeoutMs: Int = 5_000,
    /** Default read timeout for status/sensor JSON reads. */
    val readTimeoutMs: Int = 30_000,
    /** Extra read time added after device URL delay= + wait= (seconds). */
    val readTimeoutMarginMs: Int = 15_000,
    /** Minimum read timeout even when delay/wait are zero. */
    val minReadTimeoutMs: Int = 5_000,
    /** Cap read timeout so a single call cannot block forever. */
    val maxReadTimeoutMs: Int = 600_000,
)
