package me.pixka.iot.run

import me.pixka.iot.d.Device
import me.pixka.iot.s.DeviceService

/** Loads the latest device row (IP, name) from DB before HTTP calls. */
internal object JobDeviceResolver {
    fun resolve(deviceService: DeviceService, device: Device?, deviceId: Long?): Device? {
        deviceId?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        device?.id?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        device?.mac?.trim()?.takeIf { it.isNotEmpty() }?.let { return deviceService.findByMac(it) }
        return device
    }
}
