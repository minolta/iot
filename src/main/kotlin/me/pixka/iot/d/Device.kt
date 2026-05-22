package me.pixka.iot.d

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.io.Serializable
import java.util.Date

@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "iot_device")
class Device(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
    var name: String? = null,
    var code: String? = null,
    var ip: String? = null,
    var mac: String? = null,
    @Column(columnDefinition = "text")
    var description: String? = null,
    var version: String? = null,
    var lastupdate: Date? = null,
    var lastcheckin: Date? = null,
    var lastuptime: Long? = null,
) : Serializable {
    override fun toString(): String = "Device(id=$id, name=$name, code=$code)"
}
