package me.pixka.iot.d

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.io.Serializable

@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "iot_systemconfig")
class SystemConfig(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
    @Column(name = "cfg_key", unique = true, nullable = false)
    var cfg_key: String? = null,
    @Column(name = "cfg_value", length = 4000)
    var cfg_value: String? = null,
    @Column(columnDefinition = "text")
    var description: String? = null,
) : Serializable {
    override fun toString(): String = "SystemConfig(id=$id, cfg_key=$cfg_key, cfg_value=$cfg_value)"
}
