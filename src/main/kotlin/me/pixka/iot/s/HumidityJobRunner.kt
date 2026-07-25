package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class HumidityJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelayString = "\${iot.runner.fixed-delay-ms:1000}", initialDelay = 3_000)
    fun runHumidityJobs() {
        val started = taskService.loadAndRunHumidityJobs()
        if (started > 0) {
            logger.debug("Started $started humidity job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(HumidityJobRunner::class.java)
    }
}
