package me.pixka.iot.r

import me.pixka.iot.d.Pressure
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.Date

interface PressureRepository : JpaRepository<Pressure, Long> {
    fun findByDevice_idOrderByReadtimeDesc(deviceId: Long, page: Pageable): List<Pressure>

    @Query("from Pressure p where p.device_id = ?1 and p.readtime >= ?2 and p.readtime <= ?3 order by p.readtime")
    fun findByDeviceAndDateRange(deviceId: Long, start: Date, end: Date): List<Pressure>

    @Query("from Pressure p where p.device_id = ?1 order by p.readtime desc")
    fun findByDevice(deviceId: Long, page: Pageable): List<Pressure>
}
