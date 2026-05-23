package me.pixka.iot.r

import me.pixka.iot.d.JobGroup
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface JobGroupRepository : JpaRepository<JobGroup, Long> {
    fun findByName(name: String): JobGroup?

    @Query(
        """
        from JobGroup g where
        g.name like %?1%
        order by g.id
        """
    )
    fun search(search: String, page: Pageable): List<JobGroup>
}
