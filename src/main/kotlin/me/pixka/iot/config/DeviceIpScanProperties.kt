package me.pixka.iot.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "iot.device-ip-scan")
data class DeviceIpScanProperties(
    val enabled: Boolean = true,
    val filePath: String = "d:/database/ipnetwork_scan.json",
    val intervalMs: Long = 60_000,
)
