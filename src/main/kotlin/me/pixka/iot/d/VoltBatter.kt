package me.pixka.iot.d

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.io.Serializable
import java.math.BigDecimal
import java.util.Date

@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "iot_volt_batter")
class VoltBatter(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
    @ManyToOne
    @JoinColumn(name = "device_id")
    var device: Device? = null,
    @Column(insertable = false, updatable = false)
    var device_id: Long? = null,
    var v: BigDecimal? = null,
    var i: BigDecimal? = null,
    var p: BigDecimal? = null,
    var e: BigDecimal? = null,
    var readtime: Date? = null,
) : Serializable {
    override fun toString(): String = "VoltBatter(id=$id, device=${device?.name}, v=$v, readtime=$readtime)"
}
