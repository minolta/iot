package me.pixka.iot.r

import me.pixka.iot.d.JobLog
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.util.Date

interface JobLogRepository : JpaRepository<JobLog, Long> {
    fun deleteByJob_id(jobId: Long)

    fun countByJob_id(jobId: Long): Long

    @Query(
        """
        select count(l) from JobLog l
        where (?1 is null or l.job_id = ?1)
          and l.level = ?2
        """,
    )
    fun countByJobAndLevel(jobId: Long?, level: String): Long

    @Query(
        """
        select count(l) from JobLog l
        where (?1 is null or l.job_id = ?1)
          and l.logtime >= ?2
          and l.logtime <= ?3
        """,
    )
    fun countByDateRange(jobId: Long?, start: Date, end: Date): Long

    @Modifying
    @Query(
        """
        delete from JobLog l
        where l.job_id = ?1
          and l.logtime >= ?2
          and l.logtime <= ?3
        """,
    )
    fun deleteByJobAndDateRange(jobId: Long, start: Date, end: Date): Int

    fun findByJob_idOrderByLogtimeDesc(jobId: Long, page: Pageable): List<JobLog>

    @Query(
        """
        from JobLog l
        where (?1 is null or l.job_id = ?1)
          and l.logtime >= ?2
          and l.logtime <= ?3
        order by l.logtime desc
        """,
    )
    fun findByJobAndDateRange(jobId: Long?, start: Date, end: Date): List<JobLog>

    @Query(
        """
        from JobLog l
        where (?1 is null or l.job_id = ?1)
          and (
            lower(coalesce(l.message, '')) like lower(concat('%', ?2, '%'))
            or lower(coalesce(l.state, '')) like lower(concat('%', ?2, '%'))
            or lower(coalesce(l.level, '')) like lower(concat('%', ?2, '%'))
          )
        order by l.logtime desc
        """,
    )
    fun search(jobId: Long?, term: String, page: Pageable): List<JobLog>

    @Query(
        """
        from JobLog l
        where (?1 is null or l.job_id = ?1)
          and (?2 is null or l.level = ?2)
        order by l.logtime desc
        """,
    )
    fun findByJobAndLevel(jobId: Long?, level: String?, page: Pageable): List<JobLog>

    @Query(
        """
        select count(l) from JobLog l
        where (?1 is null or l.job_id = ?1)
          and (
            lower(coalesce(l.message, '')) like lower(concat('%', ?2, '%'))
            or lower(coalesce(l.state, '')) like lower(concat('%', ?2, '%'))
            or lower(coalesce(l.level, '')) like lower(concat('%', ?2, '%'))
          )
        """,
    )
    fun countSearch(jobId: Long?, term: String): Long
}
