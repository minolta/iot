package me.pixka.iot.c

import me.pixka.iot.d.FwRelease
import me.pixka.iot.s.FwService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException

/** Legacy upload path from fw/update project — JWT required (not a public OTA route). */
@RestController
class FwLegacyUploadControl(
    private val fwService: FwService,
) {
    @PostMapping("/rest/fw/upload")
    fun upload(
        @RequestParam("afile") file: MultipartFile,
        @RequestParam("ver") ver: String,
        @RequestParam("appname") appname: String,
    ): FwRelease {
        val version = ver.trim().toIntOrNull()
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid version: $ver")
        return fwService.upload(file, appname, version)
    }
}
