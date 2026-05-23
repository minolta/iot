package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.o.DeviceImportRecord
import me.pixka.iot.o.DeviceImportResult
import me.pixka.iot.r.DeviceRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Date
import java.util.Locale

@Service
class DeviceImportService(
    private val deviceService: DeviceService,
    private val deviceRepository: DeviceRepository,
) {

    @Transactional
    fun import(records: List<DeviceImportRecord>, updateExisting: Boolean = true): DeviceImportResult {
        var created = 0
        var updated = 0
        var skipped = 0
        val errors = mutableListOf<String>()
        val saved = mutableListOf<Device>()

        records.forEach { record ->
            val mac = record.mac?.trim()?.takeIf { it.isNotEmpty() }
            if (mac == null) {
                skipped++
                errors.add("Skipped record id=${record.id}: mac is required")
                return@forEach
            }

            try {
                val normalizedMac = normalizeMac(mac)
                val existing = findByMac(normalizedMac)
                if (existing == null) {
                    saved.add(deviceService.save(toDevice(record, normalizedMac)))
                    created++
                } else if (updateExisting) {
                    applyRecord(existing, record, normalizedMac)
                    saved.add(deviceService.save(existing))
                    updated++
                } else {
                    skipped++
                }
            } catch (e: Exception) {
                skipped++
                errors.add("$mac: ${e.message}")
            }
        }

        return DeviceImportResult(
            created = created,
            updated = updated,
            skipped = skipped,
            total = records.size,
            errors = errors,
            devices = saved,
        )
    }

    private fun findByMac(mac: String): Device? =
        deviceService.findByMac(mac) ?: deviceRepository.findByMacIgnoreCase(mac)

    private fun toDevice(record: DeviceImportRecord, mac: String): Device =
        Device(
            name = record.name?.trim()?.takeIf { it.isNotEmpty() } ?: mac,
            code = record.code?.trim()?.takeIf { it.isNotEmpty() },
            mac = mac,
            ip = record.ip?.trim()?.takeIf { it.isNotEmpty() },
            description = record.description?.trim()?.takeIf { it.isNotEmpty() },
            version = record.ver?.toString(),
            lastupdate = toDate(record.lastupdate),
            lastcheckin = toDate(record.lastupdate),
            lastuptime = record.lastuptime,
        )

    private fun applyRecord(device: Device, record: DeviceImportRecord, mac: String) {
        record.name?.trim()?.takeIf { it.isNotEmpty() }?.let { device.name = it }
        device.mac = mac
        record.code?.trim()?.takeIf { it.isNotEmpty() }?.let { device.code = it }
        record.ip?.trim()?.takeIf { it.isNotEmpty() }?.let { device.ip = it }
        record.description?.trim()?.takeIf { it.isNotEmpty() }?.let { device.description = it }
        record.ver?.let { device.version = it.toString() }
        toDate(record.lastupdate)?.let {
            device.lastupdate = it
            device.lastcheckin = it
        }
        record.lastuptime?.let { device.lastuptime = it }
    }

    private fun toDate(epochMillis: Long?): Date? =
        epochMillis?.takeIf { it > 0 }?.let { Date(it) }

    private fun normalizeMac(mac: String): String = mac.trim().uppercase(Locale.US)
}
