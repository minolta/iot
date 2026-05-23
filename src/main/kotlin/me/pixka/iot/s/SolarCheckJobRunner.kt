package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class SolarCheckJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelay = 5_000, initialDelay = 7_000)
    fun runSolarCheckJobs() {
        val started = taskService.loadAndRunSolarCheckJobs()
        if (started > 0) {
            logger.debug("Started $started solarcheck job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SolarCheckJobRunner::class.java)
    }
}
