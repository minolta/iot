package me.pixka.iot.r

import me.pixka.iot.d.JobType
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface JobTypeRepository : JpaRepository<JobType, Long> {
    fun findByName(name: String): JobType?

    @Query(
        """
        from JobType j where
        j.name like %?1% or
        j.description like %?1%
        order by j.id
        """
    )
    fun search(search: String, page: Pageable): List<JobType>
}
