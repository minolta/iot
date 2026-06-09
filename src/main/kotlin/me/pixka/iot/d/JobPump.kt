package me.pixka.iot.d

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.io.Serializable

@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "iot_job_pump")
class JobPump(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
    @ManyToOne
    @JoinColumn(name = "job_id")
    @JsonIgnore
    var job: Job? = null,
    @Column(insertable = false, updatable = false)
    var job_id: Long? = null,
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "device_id")
    var device: Device? = null,
    @Column(insertable = false, updatable = false)
    var device_id: Long? = null,
    /** Pump port key in device URL, e.g. d5 → http://ip/run?d5=1&delay=runtime */
    var port: String? = null,
    @Column(name = "pump_value")
    var value: Int? = 1,
    /** Pump run time (seconds) — delay query param on device /run URL */
    var runtime: Long? = null,
    var enable: Boolean? = true,
    var sortOrder: Int? = 0,
) : Serializable {

    fun resolveValue(): Int = if ((value ?: 1) != 0) 1 else 0

    override fun toString(): String =
        "JobPump(id=$id, port=$port, value=${resolveValue()}, device=${device?.name}, runtime=$runtime)"
}
