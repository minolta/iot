package me.pixka.iot.r

import me.pixka.iot.d.Job
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface JobRepository : JpaRepository<Job, Long> {
    fun findByDevice_idOrderByPriorityDescIdAsc(deviceId: Long): List<Job>

    fun findByDevice_idOrderByPriorityDescIdAsc(deviceId: Long, page: Pageable): List<Job>

    fun findByDevice_idAndEnableOrderByPriorityDescIdAsc(deviceId: Long, enable: Boolean): List<Job>

    fun findByJobtype_nameAndEnableOrderByPriorityDescIdAsc(jobTypeName: String, enable: Boolean): List<Job>

    @Query(
        """
        from Job j
        where lower(replace(j.jobtype.name, ' ', '')) = lower(replace(?1, ' ', ''))
          and j.enable = ?2
        order by j.priority desc, j.id
        """,
    )
    fun findByJobtypeNameNormalizedAndEnableOrderByPriorityDescIdAsc(
        jobTypeName: String,
        enable: Boolean,
    ): List<Job>

    fun findByDevice_idAndNameIgnoreCase(deviceId: Long, name: String): Job?

    @Query(
        """
        from Job j where
        j.name like %?1% or
        j.description like %?1% or
        j.device.name like %?1% or
        j.jobtype.name like %?1%
        order by j.priority desc, j.id
        """
    )
    fun search(search: String, page: Pageable): List<Job>
}
