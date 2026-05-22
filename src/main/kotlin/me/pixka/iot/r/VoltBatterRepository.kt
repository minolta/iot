package me.pixka.iot.r

import me.pixka.iot.d.VoltBatter
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.Date

interface VoltBatterRepository : JpaRepository<VoltBatter, Long> {
    fun findByDevice_idOrderByReadtimeDesc(deviceId: Long, page: Pageable): List<VoltBatter>

    @Query("from VoltBatter v where v.device_id = ?1 and v.readtime >= ?2 and v.readtime <= ?3 order by v.readtime")
    fun findByDeviceAndDateRange(deviceId: Long, start: Date, end: Date): List<VoltBatter>

    @Query("from VoltBatter v where v.device_id = ?1 order by v.readtime desc")
    fun findByDevice(deviceId: Long, page: Pageable): List<VoltBatter>
}
