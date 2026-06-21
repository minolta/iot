package me.pixka.iot.r

import me.pixka.iot.d.FwRelease
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface FwReleaseRepository : JpaRepository<FwRelease, Long> {
    fun findTop1ByApp_idAndVerGreaterThanOrderByIdDesc(appId: Long, ver: Int): FwRelease?

    fun findTop1ByApp_idOrderByIdDesc(appId: Long): FwRelease?

    fun findByApp_idAndVer(appId: Long, ver: Int): FwRelease?

    @Query("from FwRelease f where lower(f.app.name) like lower(concat('%', ?1, '%')) order by f.id desc")
    fun searchByAppName(term: String, page: Pageable): List<FwRelease>
}
