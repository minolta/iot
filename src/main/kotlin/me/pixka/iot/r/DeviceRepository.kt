package me.pixka.iot.r

import me.pixka.iot.d.Device
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface DeviceRepository : JpaRepository<Device, Long> {
    fun findByMac(mac: String): Device?

    fun findByMacIgnoreCase(mac: String): Device?

    @Query(
        """
        from Device d where
        d.name like %?1% or
        d.code like %?1% or
        d.ip like %?1% or
        d.mac like %?1% or
        d.description like %?1% or
        d.version like %?1%
        order by d.id
        """
    )
    fun search(search: String, page: Pageable): List<Device>
}
