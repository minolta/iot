package me.pixka.iot.d

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.io.Serializable
import java.util.Date

@JsonIgnoreProperties(ignoreUnknown = true)
class JobLog(
    var id: Long = 0,
    var job: Job? = null,
    var job_id: Long? = null,
    /** START, RUN, ERROR, COMPLETE */
    var level: String? = null,
    var message: String? = null,
    var state: String? = null,
    var logtime: Date? = null,
) : Serializable {
    override fun toString(): String = "JobLog(id=$id, job_id=$job_id, level=$level, message=$message)"
}
