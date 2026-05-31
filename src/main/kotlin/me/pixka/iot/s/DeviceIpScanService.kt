package me.pixka.iot.s

import me.pixka.iot.config.DeviceIpScanProperties
import me.pixka.iot.o.DeviceIpMapping
import me.pixka.iot.o.DeviceIpUpdateResult
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@Service
class DeviceIpScanService(
    private val properties: DeviceIpScanProperties,
    private val deviceService: DeviceService,
) {
    private val objectMapper = jacksonObjectMapper()

    fun updateFromScanFile(): DeviceIpUpdateResult? {
        val path = Paths.get(properties.filePath)
        if (!Files.isRegularFile(path)) {
            logger.info("IP scan file not found (will retry): {}", path)
            return null
        }

        return try {
            logger.info("Reading device IP mappings from {}", path)
            val mappings = readMappings(path)
            if (mappings.isEmpty()) {
                logger.debug("IP scan file is empty: {}", path)
                return DeviceIpUpdateResult(total = 0)
            }

            val result = deviceService.updateIpsByMac(mappings)
            if (result.updated > 0) {
                logger.info(
                    "Updated {} device IP(s) from {} (notFound={}, skipped={})",
                    result.updated,
                    path,
                    result.notFound,
                    result.skipped,
                )
            } else {
                logger.debug(
                    "No device IPs updated from {} (notFound={}, skipped={})",
                    path,
                    result.notFound,
                    result.skipped,
                )
            }
            result
        } catch (e: Exception) {
            logger.warn("Failed to update device IPs from {}: {}", path, e.message)
            null
        }
    }

    private fun readMappings(path: Path): List<DeviceIpMapping> =
        Files.newBufferedReader(path).use { reader ->
            objectMapper.readValue<List<DeviceIpMapping>>(reader)
        }

    companion object {
        private val logger = LoggerFactory.getLogger(DeviceIpScanService::class.java)
    }
}
