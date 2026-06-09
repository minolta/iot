package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Pressure
import me.pixka.iot.r.PressureRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import java.util.Date

@Service
class PressureService(
    private val repo: PressureRepository,
    private val deviceService: DeviceService,
) {

    fun save(reading: Pressure): Pressure {
        val device = resolveDevice(reading) ?: throw IllegalArgumentException("Device not found")
        reading.device = device
        reading.device_id = device.id
        return repo.saveAndFlush(reading)
    }

    fun find(id: Long): Pressure? = repo.findById(id).orElse(null)

    fun all(): List<Pressure> = repo.findAll()

    fun delete(id: Long): Boolean {
        if (!repo.existsById(id)) {
            return false
        }
        repo.deleteById(id)
        return true
    }

    fun edit(reading: Pressure): Pressure? {
        val existing = find(reading.id) ?: return null
        val device = resolveDevice(reading)
        if (device != null) {
            existing.device = device
            existing.device_id = device.id
        }
        existing.psi = reading.psi
        existing.readtime = reading.readtime
        return repo.saveAndFlush(existing)
    }

    fun findByDevice(deviceId: Long, page: Long?, limit: Long?): List<Pressure> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.findByDevice(deviceId, PageRequest.of(pageNumber.toInt(), pageSize.toInt()))
    }

    fun findByDeviceAndDateRange(deviceId: Long, start: Date, end: Date): List<Pressure> =
        repo.findByDeviceAndDateRange(deviceId, start, end)

    fun latestByDevice(deviceId: Long): Pressure? =
        repo.findByDevice_idOrderByReadtimeDesc(deviceId, PageRequest.of(0, 1)).firstOrNull()

    private fun resolveDevice(reading: Pressure): Device? {
        reading.device_id?.let { return deviceService.find(it) }
        reading.device?.id?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        reading.device?.mac?.let { return deviceService.findByMac(it) }
        return null
    }
}
