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
@Table(name = "iot_job_port")
class JobPort(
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
    /** GPIO port name, e.g. D1, D2, D4 */
    var port: String? = null,
    /** User logic label, e.g. High, Low */
    var logic: String? = null,
    /** Port value 0 or 1; derived from logic when omitted */
    @Column(name = "port_value")
    var value: Int? = null,
    /** How long to hold the port state, in seconds */
    var runtime: Long? = null,
    /** Wait time after runtime, in seconds */
    var waittime: Long? = null,
    /** Delay before starting port execution, in seconds */
    var startDelay: Long? = null,
    var enable: Boolean? = true,
    var sortOrder: Int? = 0,
) : Serializable {

    fun resolveValue(): Int {
        value?.let { return if (it != 0) 1 else 0 }
        logic?.trim()?.lowercase()?.let {
            if (it.contains("high") || it == "1" || it == "true" || it == "on") return 1
            if (it.contains("low") || it == "0" || it == "false" || it == "off") return 0
        }
        return 0
    }

    override fun toString(): String =
        "JobPort(id=$id, port=$port, logic=$logic, value=${resolveValue()}, device=${device?.name}, runtime=$runtime)"
}
