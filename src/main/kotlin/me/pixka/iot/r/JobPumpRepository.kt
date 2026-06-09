package me.pixka.iot.r

import me.pixka.iot.d.JobPump
import org.springframework.data.jpa.repository.JpaRepository

interface JobPumpRepository : JpaRepository<JobPump, Long> {
    fun findByJob_idOrderBySortOrderAscIdAsc(jobId: Long): List<JobPump>

    fun findByJob_idAndEnableOrderBySortOrderAscIdAsc(jobId: Long, enable: Boolean): List<JobPump>

    fun deleteByJob_id(jobId: Long)
}
