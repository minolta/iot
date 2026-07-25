package me.pixka.iot.c

import me.pixka.iot.d.SystemConfig
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.SystemConfigService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/rest/iot/config")
class SystemConfigControl(private val service: SystemConfigService) {

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody config: SystemConfig): SystemConfig = service.save(config)

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody config: SystemConfig): SystemConfig =
        service.edit(config) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "SystemConfig not found")

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): SystemConfig =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "SystemConfig not found")

    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<SystemConfig> = service.all()

    @CrossOrigin
    @PostMapping("/sn")
    fun search(@RequestBody option: SearchOption): List<SystemConfig> =
        service.search(option.search ?: "", option.page, option.limit)

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "SystemConfig not found")
        }
    }
}
