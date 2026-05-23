package me.pixka.iot.o

import me.pixka.iot.d.Device

data class DeviceImportResult(
    val created: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
    val total: Int = 0,
    val errors: List<String> = emptyList(),
    val devices: List<Device> = emptyList(),
)
