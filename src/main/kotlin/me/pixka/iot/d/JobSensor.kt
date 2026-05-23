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
@Table(name = "iot_job_sensor")
class JobSensor(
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
    var name: String? = null,
    /** Sensor type: humidity, volt, generic */
    var sensorType: String? = "humidity",
    /** HTTP path on sensor device, e.g. / or /status */
    var readPath: String? = "/",
    var enable: Boolean? = true,
    var sortOrder: Int? = 0,
) : Serializable {
    override fun toString(): String =
        "JobSensor(id=$id, name=$name, type=$sensorType, device=${device?.name})"
}
