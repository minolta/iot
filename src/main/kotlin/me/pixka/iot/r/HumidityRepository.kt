package me.pixka.iot.r

import me.pixka.iot.d.Humidity
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.Date

interface HumidityRepository : JpaRepository<Humidity, Long> {
    fun countByDevice_id(deviceId: Long): Long

    fun deleteByDevice_id(deviceId: Long)

    fun findByDevice_idOrderByReadtimeDesc(deviceId: Long, page: Pageable): List<Humidity>

    @Query("from Humidity h where h.device_id = ?1 and h.readtime >= ?2 and h.readtime <= ?3 order by h.readtime")
    fun findByDeviceAndDateRange(deviceId: Long, start: Date, end: Date): List<Humidity>

    @Query("from Humidity h where h.device_id = ?1 order by h.readtime desc")
    fun findByDevice(deviceId: Long, page: Pageable): List<Humidity>
}
