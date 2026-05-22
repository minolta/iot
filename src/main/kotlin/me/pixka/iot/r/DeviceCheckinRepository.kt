package me.pixka.iot.r

import me.pixka.iot.d.DeviceCheckin
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface DeviceCheckinRepository : JpaRepository<DeviceCheckin, Long> {
    fun findByDevice_idOrderByCheckindateDesc(deviceId: Long): List<DeviceCheckin>

    fun findTopByDevice_idOrderByCheckindateDesc(deviceId: Long): DeviceCheckin?

    @Query("from DeviceCheckin c where c.device.mac = ?1 order by c.checkindate desc")
    fun findByDeviceMac(mac: String): List<DeviceCheckin>
}
