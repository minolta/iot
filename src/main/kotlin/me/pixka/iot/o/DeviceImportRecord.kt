package me.pixka.iot.o

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
class DeviceImportRecord {
    var id: Long? = null
    var ver: Long? = null
    var name: String? = null
    var mac: String? = null
    var code: String? = null
    var ip: String? = null
    var password: String? = null
    var description: String? = null
    var lastupdate: Long? = null
    var lastuptime: Long? = null
}
