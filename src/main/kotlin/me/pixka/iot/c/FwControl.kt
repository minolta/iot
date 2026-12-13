package me.pixka.iot.c

import me.pixka.iot.d.FwRelease
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.FwService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException

/** Admin firmware upload and search (authenticated). */
@RestController
@RequestMapping("/rest/iot/fw")
class FwControl(
    private val fwService: FwService,
) {
    @PostMapping("/upload")
    fun upload(
        @RequestParam("afile") file: MultipartFile,
        @RequestParam("ver") ver: String,
        @RequestParam("appname") appname: String,
    ): FwRelease {
        val version = ver.trim().toIntOrNull()
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid version: $ver")
        return fwService.upload(file, appname, version)
    }

    @PostMapping("/sn")
    fun search(@RequestBody option: SearchOption): List<FwRelease> =
        fwService.searchReleases(option)

    @GetMapping("/apps")
    fun listApps() = fwService.listApps()

    @GetMapping("/lastversion/{appname}")
    fun lastVersion(@PathVariable appname: String): FwRelease {
        val fwApp = fwService.findAppByName(appname.trim()) ?: return FwRelease(ver = 0)
        return fwService.latestRelease(fwApp.id) ?: FwRelease(ver = 0)
    }

    @DeleteMapping("/{id}")
    fun delete(@PathVariable id: Long) {
        fwService.delete(id)
    }
}

