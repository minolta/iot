package me.pixka.iot.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "iot.device-ip-scan")
data class DeviceIpScanProperties(
    val enabled: Boolean = true,
    /** JSON array of { "mac", "ip" } — mount into container (see run.sh). */
    val filePath: String = "/app/ipt/network_scan.json",
    /** Poll interval; default 10 minutes. */
    val intervalMs: Long = 600_000,
    val initialDelayMs: Long = 10_000,
)
