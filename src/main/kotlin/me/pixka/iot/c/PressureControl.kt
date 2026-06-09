package me.pixka.iot.c

import me.pixka.iot.d.Pressure
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.PressureService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/rest/iot/pressure")
class PressureControl(private val service: PressureService) {

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody reading: Pressure): Pressure = try {
        service.save(reading)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody reading: Pressure): Pressure =
        service.edit(reading) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Reading not found")

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): Pressure =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Reading not found")

    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<Pressure> = service.all()

    @CrossOrigin
    @GetMapping("/bydevice/{deviceId}")
    fun byDevice(
        @PathVariable deviceId: Long,
        @RequestParam(required = false) page: Long?,
        @RequestParam(required = false) limit: Long?,
    ): List<Pressure> = service.findByDevice(deviceId, page, limit)

    @CrossOrigin
    @GetMapping("/latest/{deviceId}")
    fun latest(@PathVariable deviceId: Long): Pressure =
        service.latestByDevice(deviceId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No reading found for device")

    @CrossOrigin
    @PostMapping("/bydate")
    fun byDate(@RequestBody option: SearchOption): List<Pressure> {
        val deviceId = option.id ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Device id required")
        val start = option.s ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Start date required")
        val end = option.e ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "End date required")
        return service.findByDeviceAndDateRange(deviceId, start, end)
    }

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Reading not found")
        }
    }
}
