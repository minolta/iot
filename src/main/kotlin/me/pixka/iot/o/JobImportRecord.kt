package me.pixka.iot.o

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.math.BigDecimal

@JsonIgnoreProperties(ignoreUnknown = true)
class JobImportRecord {
    var name: String? = null
    var description: String? = null
    var device: JobImportDeviceRef? = null
    var device_id: Long? = null
    var jobtype: JobImportJobTypeRef? = null
    var jobtype_id: Long? = null
    var jobgroup: JobImportJobGroupRef? = null
    var jobgroup_id: Long? = null
    var enable: Boolean? = true
    var enable_logs: Boolean? = false
    var max_logs: Int? = null
    var runtime: Long? = null
    var waittime: Long? = null
    var sdate: Long? = null
    var edate: Long? = null
    var stimes: String? = null
    var etimes: String? = null
    var hlow: BigDecimal? = null
    var hhigh: BigDecimal? = null
    var pump: Long? = null
    var tlow: BigDecimal? = null
    var thigh: BigDecimal? = null
    var vlow: BigDecimal? = null
    var vhigh: BigDecimal? = null
    var priority: Int? = 0
    var ports: List<JobImportPortRecord>? = null
    var pumps: List<JobImportPumpRecord>? = null
    var sensors: List<JobImportSensorRecord>? = null
}

@JsonIgnoreProperties(ignoreUnknown = true)
data class JobImportDeviceRef(
    var id: Long? = null,
    var mac: String? = null,
    var name: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class JobImportJobTypeRef(
    var id: Long? = null,
    var name: String? = null,
    var description: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class JobImportJobGroupRef(
    var id: Long? = null,
    var name: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
class JobImportPortRecord {
    var device: JobImportDeviceRef? = null
    var device_id: Long? = null
    var port: String? = null
    var logic: String? = null
    var value: Int? = null
    var runtime: Long? = null
    var waittime: Long? = null
    var startDelay: Long? = null
    var enable: Boolean? = true
    var sortOrder: Int? = 0
}

@JsonIgnoreProperties(ignoreUnknown = true)
class JobImportPumpRecord {
    var device: JobImportDeviceRef? = null
    var device_id: Long? = null
    var port: String? = null
    var value: Int? = 1
    var runtime: Long? = null
    var enable: Boolean? = true
    var sortOrder: Int? = 0
}

@JsonIgnoreProperties(ignoreUnknown = true)
class JobImportSensorRecord {
    var device: JobImportDeviceRef? = null
    var device_id: Long? = null
    var name: String? = null
    var sensorType: String? = "humidity"
    var readPath: String? = "/"
    var enable: Boolean? = true
    var sortOrder: Int? = 0
}
