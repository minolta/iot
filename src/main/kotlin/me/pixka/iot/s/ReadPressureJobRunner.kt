package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class ReadPressureJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelayString = "\${iot.runner.fixed-delay-ms:1000}", initialDelay = 5_000)
    fun runReadPressureJobs() {
        val started = taskService.loadAndRunReadPressureJobs()
        if (started > 0) {
            logger.debug("Started $started pressure job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ReadPressureJobRunner::class.java)
    }
}
