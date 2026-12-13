package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class ReadHtJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelayString = "\${iot.runner.fixed-delay-ms:1000}", initialDelay = 4_000)
    fun runReadHtJobs() {
        val started = taskService.loadAndRunReadHtJobs()
        if (started > 0) {
            logger.debug("Started $started readht job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ReadHtJobRunner::class.java)
    }
}
