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
import java.util.Date

@JsonIgnoreProperties(ignoreUnknown = true)
@Entity
@Table(name = "iot_job_log")
class JobLog(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0,
    @ManyToOne
    @JoinColumn(name = "job_id")
    var job: Job? = null,
    @Column(insertable = false, updatable = false)
    var job_id: Long? = null,
    /** START, RUN, ERROR, COMPLETE */
    var level: String? = null,
    @Column(columnDefinition = "text")
    var message: String? = null,
    var state: String? = null,
    var logtime: Date? = null,
) : Serializable {
    override fun toString(): String = "JobLog(id=$id, job_id=$job_id, level=$level, message=$message)"
}
