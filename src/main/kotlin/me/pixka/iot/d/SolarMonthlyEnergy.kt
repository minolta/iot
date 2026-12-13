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
@Table(name = "iot_solar_monthly_energy")
class SolarMonthlyEnergy(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,

    @ManyToOne
    @JoinColumn(name = "device_id")
    var device: Device? = null,

    @Column(insertable = false, updatable = false)
    var device_id: Long? = null,

    @ManyToOne
    @JoinColumn(name = "job_id")
    var job: Job? = null,

    @Column(insertable = false, updatable = false)
    var job_id: Long? = null,

    var e: BigDecimal? = null,

    var m: Int? = null,

    var y: Int? = null,

    var lastupdate: Date? = null,

    var last_tde: BigDecimal? = null,
) : Serializable {
    override fun toString(): String =
        "SolarMonthlyEnergy(id=$id, device=${device?.name}, job=${job?.name}, e=$e, m=$m, y=$y, lastupdate=$lastupdate)"
}
