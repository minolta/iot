package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class TempJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelayString = "\${iot.runner.fixed-delay-ms:1000}", initialDelay = 5_000)
    fun runTempJobs() {
        val started = taskService.loadAndRunTempJobs()
        if (started > 0) {
            logger.debug("Started $started tempwork job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(TempJobRunner::class.java)
    }
}
