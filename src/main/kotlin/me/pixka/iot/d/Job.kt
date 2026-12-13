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
import jakarta.persistence.Transient
import java.io.Serializable
import java.math.BigDecimal
import java.util.Date

@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "iot_job")
class Job(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
    var name: String? = null,
    @Column(columnDefinition = "text")
    var description: String? = null,
    @ManyToOne
    @JoinColumn(name = "device_id")
    var device: Device? = null,
    @Column(insertable = false, updatable = false)
    var device_id: Long? = null,
    @ManyToOne
    @JoinColumn(name = "jobtype_id")
    var jobtype: JobType? = null,
    @Column(insertable = false, updatable = false)
    var jobtype_id: Long? = null,
    var enable: Boolean? = true,
    /** When true, job run events are kept in memory for the job log API */
    var enable_logs: Boolean? = false,
    /** Email recipient(s) for notifications */
    var email: String? = null,
    /** When true, send email notification on successful completion */
    var notify_on_complete: Boolean? = false,
    /** When true, send email notification on error or interruption */
    var notify_on_error: Boolean? = false,
    /** Custom log limit for this job (overrides default maxPerJob) */
    var max_logs: Int? = null,
    var runtime: Long? = null,
    var waittime: Long? = null,
    var sdate: Date? = null,
    var edate: Date? = null,
    /** Daily start time, e.g. "09:00" or "9:00 AM" */
    var stimes: String? = null,
    /** Daily end time, e.g. "16:00" or "4:00 PM" */
    var etimes: String? = null,
    /** Minimum humidity to trigger port actions */
    var hlow: BigDecimal? = null,
    /** Maximum humidity to trigger port actions */
    var hhigh: BigDecimal? = null,
    /** Pump run time (seconds) — humidity job calls http://device/run?d5=1&delay=pump */
    var pump: Long? = null,
    /** Minimum temperature to trigger port actions */
    var tlow: BigDecimal? = null,
    /** Maximum temperature to trigger port actions */
    var thigh: BigDecimal? = null,
    /** Minimum voltage/vbatt to trigger port actions */
    var vlow: BigDecimal? = null,
    /** Maximum voltage/vbatt to trigger port actions */
    var vhigh: BigDecimal? = null,
    var priority: Int? = 0,
    @ManyToOne
    @JoinColumn(name = "jobgroup_id")
    var jobgroup: JobGroup? = null,
    @Column(insertable = false, updatable = false)
    var jobgroup_id: Long? = null,
    @Transient
    var ports: List<JobPort>? = null,
    @Transient
    var sensors: List<JobSensor>? = null,
    @Transient
    var pumps: List<JobPump>? = null,
) : Serializable {
    override fun toString(): String = "Job(id=$id, name=$name, device=${device?.name}, jobtype=${jobtype?.name})"
}
