package me.pixka.iot.s

import me.pixka.iot.d.Job
import me.pixka.iot.d.SolarMonthlyEnergy
import me.pixka.iot.r.SolarMonthlyEnergyRepository
import me.pixka.iot.run.SolarConfigParser
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

@Service
class SolarMonthlyEnergyService(
    private val repository: SolarMonthlyEnergyRepository,
) {

    fun recordEnergy(
        job: Job,
        tdeValue: BigDecimal,
        now: LocalDate = LocalDate.now(),
    ): SolarMonthlyEnergy? {
        val device = job.device ?: return null
        val deviceId = device.id

        val resetDay = SolarConfigParser.parseResetDay(job.description) ?: 22

        // Determine cycle month (m) and year (y)
        val (y, m) = getBillingPeriod(now, resetDay)

        var record = repository.findByDeviceIdAndYAndM(deviceId, y, m)
            ?: repository.findByJobIdAndYAndM(job.id, y, m)

        val currentRuntime = Date()

        if (record == null) {
            record = SolarMonthlyEnergy(
                device = device,
                job = job,
                e = tdeValue,
                m = m,
                y = y,
                lastupdate = currentRuntime,
                last_tde = tdeValue,
            )
            logger.info(
                "Created new SolarMonthlyEnergy record dev#$deviceId job#${job.id} m=$m y=$y e=$tdeValue resetday=$resetDay",
            )
        } else {
            val lastUpdateDate = record.lastupdate?.toInstant()
                ?.atZone(ZoneId.systemDefault())
                ?.toLocalDate()

            val existingE = record.e ?: BigDecimal.ZERO
            val lastTde = record.last_tde ?: BigDecimal.ZERO

            if (lastUpdateDate == null || lastUpdateDate.isBefore(now)) {
                // New day: add full daily Tde
                record.e = existingE.add(tdeValue)
                record.last_tde = tdeValue
                record.lastupdate = currentRuntime
                logger.info(
                    "Updated SolarMonthlyEnergy new day dev#$deviceId m=$m y=$y e=${record.e} (+tde $tdeValue)",
                )
            } else {
                // Same day: add delta if tde increases during the day
                if (tdeValue.compareTo(lastTde) > 0) {
                    val delta = tdeValue.subtract(lastTde)
                    record.e = existingE.add(delta)
                    record.last_tde = tdeValue
                    record.lastupdate = currentRuntime
                    logger.info(
                        "Updated SolarMonthlyEnergy intra-day dev#$deviceId m=$m y=$y e=${record.e} (+delta $delta)",
                    )
                } else {
                    record.lastupdate = currentRuntime
                }
            }
        }

        return repository.save(record)
    }

    /**
     * Calculates the billing cycle (y, m) for a given date and reset day.
     * E.g. resetDay = 22:
     * - Sept 23 (day 23 > 22) belongs to month 9, year 2026.
     * - Oct 22 (day 22 <= 22) still belongs to month 9, year 2026.
     * - Oct 23 (day 23 > 22) belongs to month 10, year 2026.
     */
    fun getBillingPeriod(date: LocalDate, resetDay: Int): Pair<Int, Int> {
        return if (date.dayOfMonth > resetDay) {
            Pair(date.year, date.monthValue)
        } else {
            val prev = date.minusMonths(1)
            Pair(prev.year, prev.monthValue)
        }
    }

    fun findByDevice(deviceId: Long): List<SolarMonthlyEnergy> =
        repository.findByDeviceIdOrderByYDescMDesc(deviceId)

    fun findAll(): List<SolarMonthlyEnergy> =
        repository.findAllByOrderByYDescMDesc()

    fun find(id: Long): SolarMonthlyEnergy? =
        repository.findById(id).orElse(null)

    fun delete(id: Long) {
        repository.deleteById(id)
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SolarMonthlyEnergyService::class.java)
    }
}
