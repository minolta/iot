package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.s.JobLogService
import org.slf4j.Logger

/** Writes to SLF4J and in-memory job logs when [Job.enable_logs] is true. */
internal class JobRunLogger(
    private val job: Job,
    private val jobLogService: JobLogService,
    private val logger: Logger,
) {
    fun info(message: String, state: String? = null) {
        logger.info(message)
        jobLogService.append(job.id, LoggingJobWorker.LEVEL_RUN, message, state ?: message)
    }

    fun warn(message: String, state: String? = null) {
        logger.warn(message)
        jobLogService.append(job.id, "WARN", message, state ?: message)
    }

    fun error(message: String, state: String? = null) {
        logger.error(message)
        jobLogService.append(job.id, LoggingJobWorker.LEVEL_ERROR, message, state ?: message)
    }
}
