package me.pixka.iot.s

import me.pixka.iot.run.PortJobWorker
import me.pixka.iot.run.ReadHtJobWorker
import me.pixka.iot.run.ReadPressureJobWorker
import me.pixka.iot.run.ReadVJobWorker
import me.pixka.iot.run.SolarCheckJobWorker
import me.pixka.iot.run.SolarMonthlyEnergyJobWorker
import me.pixka.iot.run.SolarRunJobWorker
import me.pixka.iot.run.TempJobWorker
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

@Component
class JobTypeSeeder(
    private val jobTypeService: JobTypeService,
) {
    @EventListener(ApplicationReadyEvent::class)
    fun seedDefaultJobTypes() {
        var created = 0
        DEFAULT_JOB_TYPES.forEach { (name, description) ->
            val existing = jobTypeService.findByName(name)
            jobTypeService.ensureJobType(name, description)
            if (existing == null) {
                created++
            }
        }
        log.info("Ensured {} default job type(s) ({} created)", DEFAULT_JOB_TYPES.size, created)
    }

    companion object {
        private val log = LoggerFactory.getLogger(JobTypeSeeder::class.java)

        private val DEFAULT_JOB_TYPES = listOf(
            ReadHtJobWorker.JOB_TYPE_NAME to "Read humidity and temperature from device sensors",
            ReadVJobWorker.JOB_TYPE_NAME to "Read voltage and battery data from device sensors",
            ReadPressureJobWorker.JOB_TYPE_NAME to "Read pressure (psi) from device JSON sensors",
            "pressure" to "Pressure job alias (legacy pressure)",
            TempJobWorker.JOB_TYPE_NAME to "Temperature control job with port and sensor logic",
            PortJobWorker.JOB_TYPE_NAME to "Control device ports based on conditions",
            SolarCheckJobWorker.JOB_TYPE_NAME to "Check solar panel status and readings",
            SolarRunJobWorker.JOB_TYPE_NAME to "Run solar charging and port control logic",
            SolarMonthlyEnergyJobWorker.JOB_TYPE_NAME to "Record monthly solar energy generation by billing cycle",
            SolarMonthlyEnergyJobWorker.JOB_TYPE_NAME_ALIAS to "Record monthly solar energy generation alias",
            "humidity" to "Read humidity and control ports by humidity thresholds",
            "runhbyd1" to "Humidity job alias (legacy runhbyd1)",
            "readhumidity" to "Humidity job alias (legacy readhumidity)",
        )
    }
}
