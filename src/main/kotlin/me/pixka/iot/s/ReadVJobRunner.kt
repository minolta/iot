package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class ReadVJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelay = 1_000, initialDelay = 4_500)
    fun runReadVJobs() {
        val started = taskService.loadAndRunReadVJobs()
        if (started > 0) {
            logger.debug("Started $started readv job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ReadVJobRunner::class.java)
    }
}
