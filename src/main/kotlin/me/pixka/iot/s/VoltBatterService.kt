package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.VoltBatter
import me.pixka.iot.r.VoltBatterRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import java.util.Date

@Service
class VoltBatterService(
    private val repo: VoltBatterRepository,
    private val deviceService: DeviceService,
) {

    fun save(reading: VoltBatter): VoltBatter {
        val device = resolveDevice(reading) ?: throw IllegalArgumentException("Device not found")
        reading.device = device
        reading.device_id = device.id
        return repo.saveAndFlush(reading)
    }

    fun find(id: Long): VoltBatter? = repo.findById(id).orElse(null)

    fun all(): List<VoltBatter> = repo.findAll()

    fun delete(id: Long): Boolean {
        if (!repo.existsById(id)) {
            return false
        }
        repo.deleteById(id)
        return true
    }

    fun edit(reading: VoltBatter): VoltBatter? {
        val existing = find(reading.id) ?: return null
        val device = resolveDevice(reading)
        if (device != null) {
            existing.device = device
            existing.device_id = device.id
        }
        existing.v = reading.v
        existing.i = reading.i
        existing.p = reading.p
        existing.e = reading.e
        existing.readtime = reading.readtime
        return repo.saveAndFlush(existing)
    }

    fun findByDevice(deviceId: Long, page: Long?, limit: Long?): List<VoltBatter> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.findByDevice(deviceId, PageRequest.of(pageNumber.toInt(), pageSize.toInt()))
    }

    fun findByDeviceAndDateRange(deviceId: Long, start: Date, end: Date): List<VoltBatter> =
        repo.findByDeviceAndDateRange(deviceId, start, end)

    fun latestByDevice(deviceId: Long): VoltBatter? =
        repo.findByDevice_idOrderByReadtimeDesc(deviceId, PageRequest.of(0, 1)).firstOrNull()

    private fun resolveDevice(reading: VoltBatter): Device? {
        reading.device_id?.let { return deviceService.find(it) }
        reading.device?.id?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        reading.device?.mac?.let { return deviceService.findByMac(it) }
        return null
    }
}
