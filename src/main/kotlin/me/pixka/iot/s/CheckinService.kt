package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.DeviceCheckin
import me.pixka.iot.o.CheckinRequest
import me.pixka.iot.r.DeviceCheckinRepository
import org.springframework.stereotype.Service
import java.util.Date

@Service
class CheckinService(
    private val checkinRepo: DeviceCheckinRepository,
    private val deviceService: DeviceService,
) {

    @Synchronized
    fun checkin(request: CheckinRequest): Device {
        val mac = request.mac?.takeIf { it.isNotBlank() }
            ?: request.device?.mac?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("mac is required")

        val ip = request.ip?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("ip is required")

        var device = deviceService.findByMac(mac)
        if (device == null && request.device?.id?.let { it > 0 } == true) {
            device = deviceService.find(request.device!!.id)
        }
        if (device == null) {
            device = deviceService.findOrCreate(mac)
        }

        if (!request.name.isNullOrBlank()) {
            device.name = request.name
        }
        if (!request.code.isNullOrBlank()) {
            device.code = request.code
        }

        device = deviceService.updateFromCheckin(device, ip, request.version, request.uptime)
        saveCheckin(device, ip, request.uptime, request.version)
        return device
    }

    fun lastCheckin(deviceId: Long): Date? =
        checkinRepo.findTopByDevice_idOrderByCheckindateDesc(deviceId)?.checkindate

    fun checkinHistory(deviceId: Long): List<DeviceCheckin> =
        checkinRepo.findByDevice_idOrderByCheckindateDesc(deviceId)

    private fun saveCheckin(device: Device, ip: String, uptime: Long?, version: String?): DeviceCheckin {
        val checkin = DeviceCheckin(
            device = device,
            device_id = device.id,
            ip = ip,
            uptime = uptime,
            version = version,
            checkindate = Date(),
        )
        return checkinRepo.saveAndFlush(checkin)
    }
}
