package me.pixka.iot.s

import me.pixka.iot.d.Job
import me.pixka.iot.d.VoltBatter
import org.springframework.stereotype.Service
import java.math.BigDecimal

@Service
class ReadVDataService(
    private val voltBatterService: VoltBatterService,
    private val jobSensorService: JobSensorService,
) {
    fun latestReadingsForSolar(job: Job): List<VoltBatter> {
        val deviceIds = jobSensorService.findEnabledByJobId(job.id)
            .mapNotNull { it.device_id ?: it.device?.id }
            .distinct()

        if (deviceIds.isNotEmpty()) {
            return deviceIds.mapNotNull { voltBatterService.latestByDevice(it) }
        }

        val jobDeviceId = job.device_id ?: job.device?.id ?: return emptyList()
        return listOfNotNull(voltBatterService.latestByDevice(jobDeviceId))
    }

    fun formatForStatus(readings: List<VoltBatter>): String? {
        if (readings.isEmpty()) {
            return null
        }
        return readings.joinToString(" ") { reading ->
            "vbatt v=${formatDecimal(reading.v)} i=${formatDecimal(reading.i)} p=${formatDecimal(reading.p)}"
        }
    }

    private fun formatDecimal(value: BigDecimal?): String =
        value?.stripTrailingZeros()?.toPlainString() ?: "-"
}
