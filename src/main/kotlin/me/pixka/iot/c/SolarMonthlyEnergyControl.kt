package me.pixka.iot.c

import me.pixka.iot.d.SolarMonthlyEnergy
import me.pixka.iot.s.SolarMonthlyEnergyService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/rest/iot/solarmonthlyenergy")
class SolarMonthlyEnergyControl(
    private val service: SolarMonthlyEnergyService,
) {

    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<SolarMonthlyEnergy> = service.findAll()

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): SolarMonthlyEnergy =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "SolarMonthlyEnergy record not found")

    @CrossOrigin
    @GetMapping("/bydevice/{deviceId}")
    fun byDevice(@PathVariable deviceId: Long): List<SolarMonthlyEnergy> =
        service.findByDevice(deviceId)

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        service.delete(id)
    }
}
