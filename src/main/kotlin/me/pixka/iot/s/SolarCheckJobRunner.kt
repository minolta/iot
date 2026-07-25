package me.pixka.iot.s

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class SolarCheckJobRunner(
    private val taskService: TaskService,
    private val checkTimeService: CheckTimeService,
) {
    @Scheduled(fixedDelayString = "\${iot.runner.fixed-delay-ms:1000}", initialDelay = 7_000)
    fun runSolarCheckJobs() {
        val jobs = taskService.loadSolarCheckJobs()
        if (jobs.isEmpty()) {
            return
        }
        val started = taskService.loadAndRunSolarCheckJobs()
        if (started > 0) {
            logger.debug("Started $started solarcheck job(s)")
            return
        }
        for (job in jobs) {
            when {
                job.enable == false ->
                    logger.debug("SolarCheck job id=${job.id} skipped - disabled")
                !checkTimeService.checkTime(job) ->
                    logger.debug(
                        "SolarCheck job id=${job.id} skipped - outside schedule " +
                            "stimes=${job.stimes} etimes=${job.etimes}",
                    )
                taskService.checkRun(job) ->
                    logger.debug("SolarCheck job id=${job.id} skipped - already running")
                else ->
                    logger.debug("SolarCheck job id=${job.id} skipped - blocked by job group or start race")
            }
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SolarCheckJobRunner::class.java)
    }
}
