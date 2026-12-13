package me.pixka.iot.r

import me.pixka.iot.d.SolarMonthlyEnergy
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface SolarMonthlyEnergyRepository : JpaRepository<SolarMonthlyEnergy, Long> {
    fun findByDeviceIdAndYAndM(deviceId: Long, y: Int, m: Int): SolarMonthlyEnergy?
    fun findByJobIdAndYAndM(jobId: Long, y: Int, m: Int): SolarMonthlyEnergy?
    fun findByDeviceIdOrderByYDescMDesc(deviceId: Long): List<SolarMonthlyEnergy>
    fun findAllByOrderByYDescMDesc(): List<SolarMonthlyEnergy>
}
