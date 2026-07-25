package me.pixka.iot.r

import me.pixka.iot.d.SystemConfig
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface SystemConfigRepository : JpaRepository<SystemConfig, Long> {
    @Query("from SystemConfig c where c.cfg_key = ?1")
    fun findByCfgKey(cfgKey: String): SystemConfig?

    @Query(
        """
        from SystemConfig c where
        c.cfg_key like %?1% or
        c.description like %?1%
        order by c.id
        """
    )
    fun search(search: String, page: Pageable): List<SystemConfig>
}
