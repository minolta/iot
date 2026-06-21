package me.pixka.iot.c

import me.pixka.iot.d.FwRelease
import me.pixka.iot.s.FwService
import org.slf4j.LoggerFactory
import org.springframework.core.io.InputStreamResource
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import java.io.FileInputStream

/**
 * Device OTA endpoints (legacy paths from fw/update project).
 * Public — no auth — so existing devices can check and download firmware.
 */
@RestController
class FwDeviceControl(
    private val fwService: FwService,
) {
    @GetMapping("/rest/fw/update/{app}/{version}")
    fun update(
        @PathVariable app: String,
        @PathVariable version: Int,
    ): ResponseEntity<InputStreamResource> {
        val fwApp = fwService.findAppByName(app)
            ?: return ResponseEntity.status(HttpStatus.NOT_MODIFIED).build()

        val newer = fwService.newerRelease(fwApp.id, version)
            ?: return ResponseEntity.status(HttpStatus.NOT_MODIFIED).build()

        val file = fwService.resolveFile(newer)
        val headers = HttpHeaders().apply {
            contentType = MediaType.APPLICATION_OCTET_STREAM
            setContentDispositionFormData("attachment", "fw.bin")
            contentLength = file.length()
            set("x-MD5", newer.crc.orEmpty())
        }
        logger.info("OTA download app={} clientVer={} newVer={} crc={}", app, version, newer.ver, newer.crc)
        val stream = InputStreamResource(FileInputStream(file))
        return ResponseEntity(stream, headers, HttpStatus.OK)
    }

    @GetMapping("/rest/fw/check/{app}/{version}")
    fun checkFirmware(
        @PathVariable app: String,
        @PathVariable version: Int,
    ): FwRelease {
        val fwApp = fwService.findAppByName(app) ?: return emptyRelease()
        return fwService.newerRelease(fwApp.id, version) ?: emptyRelease()
    }

    @GetMapping("/rest/fw/lastversion/{appname}")
    fun lastFirmware(@PathVariable appname: String): FwRelease {
        val fwApp = fwService.findAppByName(appname) ?: return emptyRelease()
        return fwService.latestRelease(fwApp.id) ?: emptyRelease()
    }

    @GetMapping("/rest/app/lastversion/{app}")
    fun lastVersionNumber(@PathVariable app: String): Int {
        val fwApp = fwService.findAppByName(app) ?: return 0
        return fwService.latestRelease(fwApp.id)?.ver ?: 0
    }

    private fun emptyRelease(): FwRelease = FwRelease(ver = 0)

    companion object {
        private val logger = LoggerFactory.getLogger(FwDeviceControl::class.java)
    }
}
