package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.o.DeviceIpMapping
import me.pixka.iot.o.DeviceIpUpdateResult
import me.pixka.iot.r.DeviceRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Date
import java.util.Locale

@Service
class DeviceService(private val repo: DeviceRepository) {

    fun save(device: Device): Device = repo.saveAndFlush(device)

    fun find(id: Long): Device? = repo.findById(id).orElse(null)

    fun findByMac(mac: String): Device? = repo.findByMac(mac)

    fun findByMacIgnoreCase(mac: String): Device? = repo.findByMacIgnoreCase(mac)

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

    @Transactional
    fun updateIpsByMac(mappings: List<DeviceIpMapping>): DeviceIpUpdateResult {
        var updated = 0
        var notFound = 0
        var skipped = 0
        val errors = mutableListOf<String>()
        val saved = mutableListOf<Device>()

        mappings.forEach { mapping ->
            val mac = mapping.mac?.trim()?.takeIf { it.isNotEmpty() }
            val ip = mapping.ip?.trim()?.takeIf { it.isNotEmpty() }
            if (mac == null || ip == null) {
                skipped++
                errors.add("Skipped entry: mac and ip are required")
                return@forEach
            }

            val normalizedMac = normalizeMac(mac)
            val device = findByMac(normalizedMac)
                ?: findByMacIgnoreCase(normalizedMac)
                ?: findByMacIgnoreCase(mac)
            if (device == null) {
                notFound++
                errors.add("Device not found: $mac")
                return@forEach
            }

            device.ip = ip
            device.lastupdate = Date()
            saved.add(save(device))
            updated++
        }

        return DeviceIpUpdateResult(
            updated = updated,
            notFound = notFound,
            skipped = skipped,
            total = mappings.size,
            errors = errors,
            devices = saved,
        )
    }

    private fun normalizeMac(mac: String): String = mac.trim().uppercase(Locale.US)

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
