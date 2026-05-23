package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class PortJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelay = 5_000, initialDelay = 6_000)
    fun runPortJobs() {
        val started = taskService.loadAndRunPortJobs()
        if (started > 0) {
            logger.debug("Started $started portjob(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(PortJobRunner::class.java)
    }
}
