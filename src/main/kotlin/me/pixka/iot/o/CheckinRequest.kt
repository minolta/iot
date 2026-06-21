package me.pixka.iot.o

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import me.pixka.iot.d.Device

@JsonIgnoreProperties(ignoreUnknown = true)
class CheckinRequest(
    var mac: String? = null,
    var ip: String? = null,
    var code: String? = null,
    var name: String? = null,
    var version: String? = null,
    var uptime: Long? = null,
    var device: Device? = null,
) {
    fun resolvedName(): String? =
        name?.trim()?.takeIf { it.isNotEmpty() }
            ?: device?.name?.trim()?.takeIf { it.isNotEmpty() }

    fun resolvedCode(): String? =
        code?.trim()?.takeIf { it.isNotEmpty() }
            ?: device?.code?.trim()?.takeIf { it.isNotEmpty() }

    override fun toString(): String = "CheckinRequest(mac=$mac, ip=$ip, name=$name, uptime=$uptime)"
}
