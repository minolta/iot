package me.pixka.iot.r

import me.pixka.iot.d.JobPort
import org.springframework.data.jpa.repository.JpaRepository

interface JobPortRepository : JpaRepository<JobPort, Long> {
    fun findByJob_idOrderBySortOrderAscIdAsc(jobId: Long): List<JobPort>

    fun findByJob_idAndEnableOrderBySortOrderAscIdAsc(jobId: Long, enable: Boolean): List<JobPort>

    fun deleteByJob_id(jobId: Long)
}
