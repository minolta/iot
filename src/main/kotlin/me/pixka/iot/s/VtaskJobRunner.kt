package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class VtaskJobRunner(
    private val taskService: TaskService,
) {
    @Scheduled(fixedDelayString = "\${iot.runner.fixed-delay-ms:1000}", initialDelay = 5_000)
    fun runVtaskJobs() {
        val started = taskService.loadAndRunVtaskJobs()
        if (started > 0) {
            logger.debug("Started $started vtask job(s)")
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(VtaskJobRunner::class.java)
    }
}
