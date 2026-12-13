package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class SolarMonthlyEnergyRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelayString = "\${iot.runner.fixed-delay-ms:1000}", initialDelay = 10_000)
    fun runJobs() {
        val started = taskService.loadAndRunSolarMonthlyEnergyJobs()
        if (started > 0) {
            logger.debug("Started $started solar monthly energy job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SolarMonthlyEnergyRunner::class.java)
    }
}
