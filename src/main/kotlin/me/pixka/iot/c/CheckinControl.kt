package me.pixka.iot.c

import me.pixka.iot.d.Device
import me.pixka.iot.d.DeviceCheckin
import me.pixka.iot.o.CheckinRequest
import me.pixka.iot.s.CheckinService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.util.Date

@RestController
@RequestMapping("/rest/iot/checkin")
class CheckinControl(private val service: CheckinService) {

    @CrossOrigin
    @PostMapping
    fun checkin(@RequestBody request: CheckinRequest): Device = try {
        service.checkin(request)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @PostMapping("/notify")
    fun notify(@RequestBody request: CheckinRequest): Device = checkin(request)

    @CrossOrigin
    @GetMapping("/{mac}/{ip}/{uptime}")
    fun checkinGet(
        @PathVariable mac: String,
        @PathVariable ip: String,
        @PathVariable uptime: Long,
    ): Device = try {
        service.checkin(CheckinRequest(mac = mac, ip = ip, uptime = uptime))
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @GetMapping("/last/{deviceId}")
    fun lastCheckin(@PathVariable deviceId: Long): Date? =
        service.lastCheckin(deviceId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No checkin found for device")

    @CrossOrigin
    @GetMapping("/history/{deviceId}")
    fun history(@PathVariable deviceId: Long): List<DeviceCheckin> = service.checkinHistory(deviceId)
}
