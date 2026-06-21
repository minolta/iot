package me.pixka.iot.r

import me.pixka.iot.d.FwApp
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface FwAppRepository : JpaRepository<FwApp, Long> {
    fun findByName(name: String): FwApp?

    @Query("from FwApp a where lower(a.name) like lower(concat('%', ?1, '%')) order by a.name")
    fun searchByName(term: String): List<FwApp>
}
