package me.pixka.iot.c

import me.pixka.iot.d.Device
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.DeviceService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/rest/iot/device")
class DeviceControl(private val service: DeviceService) {

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody device: Device): Device = service.save(device)

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody device: Device): Device =
        service.edit(device) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found")

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): Device =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found")

    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<Device> = service.all()

    @CrossOrigin
    @PostMapping("/sn")
    fun search(@RequestBody option: SearchOption): List<Device> =
        service.search(option.search ?: "", option.page, option.limit)

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found")
        }
    }
}
