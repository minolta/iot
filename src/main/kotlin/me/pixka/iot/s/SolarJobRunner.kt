package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class SolarJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelayString = "\${iot.runner.fixed-delay-ms:1000}", initialDelay = 8_000)
    fun runSolarJobs() {
        val started = taskService.loadAndRunSolarJobs()
        if (started > 0) {
            logger.debug("Started $started solar job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SolarJobRunner::class.java)
    }
}
