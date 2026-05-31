package me.pixka.iot.s

import me.pixka.iot.config.DeviceIpScanProperties
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class DeviceIpScanRunner(
    private val properties: DeviceIpScanProperties,
    private val deviceIpScanService: DeviceIpScanService,
) {
    @Scheduled(
        fixedDelayString = "\${iot.device-ip-scan.interval-ms:60000}",
        initialDelayString = "\${iot.device-ip-scan.initial-delay-ms:10000}",
    )
    fun syncDeviceIpsFromScanFile() {
        if (!properties.enabled) {
            return
        }
        logger.debug("Device IP scan tick: {}", properties.filePath)
        deviceIpScanService.updateFromScanFile()
    }

    companion object {
        private val logger = LoggerFactory.getLogger(DeviceIpScanRunner::class.java)
    }
}
