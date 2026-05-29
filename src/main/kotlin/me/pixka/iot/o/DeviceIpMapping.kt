package me.pixka.iot.o

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class DeviceIpMapping(
    var ip: String? = null,
    var mac: String? = null,
)
