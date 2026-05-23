package me.pixka.iot.r

import me.pixka.iot.d.JobSensor
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface JobSensorRepository : JpaRepository<JobSensor, Long> {
    fun findByJob_idOrderBySortOrderAscIdAsc(jobId: Long): List<JobSensor>

    fun findByJob_idAndEnableOrderBySortOrderAscIdAsc(jobId: Long, enable: Boolean): List<JobSensor>

    fun deleteByJob_id(jobId: Long)

    @Query(
        """
        select js from JobSensor js
        join js.job j
        where j.device_id = :deviceId
        order by js.sortOrder asc, js.id asc
        """
    )
    fun findByJobDeviceId(deviceId: Long): List<JobSensor>
}
