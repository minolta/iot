package me.pixka.iot.d

data class DeviceStatusResult(
    val ip: String,
    val status: DigitalStatus?,
    val error: String? = null
)