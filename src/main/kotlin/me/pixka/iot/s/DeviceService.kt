package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.r.DeviceRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service

@Service
class DeviceService(private val repo: DeviceRepository) {

    fun save(device: Device): Device = repo.saveAndFlush(device)

    fun find(id: Long): Device? = repo.findById(id).orElse(null)

    fun findByMac(mac: String): Device? = repo.findByMac(mac)

    fun findOrCreate(mac: String): Device {
        findByMac(mac)?.let { return it }
        return save(
            Device(
                name = "New device $mac",
                mac = mac,
                code = mac,
            )
        )
    }

    fun updateFromCheckin(device: Device, ip: String?, version: String?, uptime: Long?): Device {
        device.ip = ip
        if (!version.isNullOrBlank()) {
            device.version = version
        }
        device.lastupdate = java.util.Date()
        device.lastcheckin = device.lastupdate
        device.lastuptime = uptime
        return save(device)
    }

    fun all(): List<Device> = repo.findAll()

    fun delete(id: Long): Boolean {
        if (!repo.existsById(id)) {
            return false
        }
        repo.deleteById(id)
        return true
    }

    fun search(search: String, page: Long?, limit: Long?): List<Device> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.search(search, PageRequest.of(pageNumber.toInt(), pageSize.toInt()))
    }

    fun edit(device: Device): Device? {
        val existing = find(device.id) ?: return null
        existing.name = device.name
        existing.code = device.code
        existing.ip = device.ip
        existing.mac = device.mac
        existing.description = device.description
        existing.version = device.version
        return save(existing)
    }
}
