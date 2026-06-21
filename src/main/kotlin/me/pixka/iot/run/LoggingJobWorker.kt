package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.s.JobLogService
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Persists START / RUN / ERROR / COMPLETE entries when [Job.enable_logs] is true.
 */
class LoggingJobWorker(
    private val delegate: JobRunInterface,
    private val jobLogService: JobLogService,
) : JobRunInterface {
    override fun getJobId(): Long = delegate.getJobId()

    override fun getJob(): Job = delegate.getJob()

    override fun runStatus(): Boolean = delegate.runStatus()

    override fun setRun(running: Boolean) {
        delegate.setRun(running)
    }

    override fun state(): String? = delegate.state()

    override fun startRun(): Date? = delegate.startRun()

    override fun run() {
        val job = delegate.getJob()
        if (job.enable_logs != true) {
            delegate.run()
            return
        }

        val jobId = job.id
        jobLogService.append(jobId, LEVEL_START, "Job started", null)
        var lastLoggedState: String? = null
        val monitor = Thread(
            {
                while (delegate.runStatus() && !Thread.currentThread().isInterrupted) {
                    val currentState = delegate.state()
                    if (!currentState.isNullOrBlank() && currentState != lastLoggedState) {
                        jobLogService.append(jobId, LEVEL_RUN, currentState, currentState)
                        lastLoggedState = currentState
                    }
                    try {
                        TimeUnit.MILLISECONDS.sleep(500)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return@Thread
                    }
                }
            },
            "job-log-monitor-${jobId}",
        )
        monitor.isDaemon = true
        monitor.start()

        try {
            delegate.run()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            jobLogService.append(
                jobId,
                LEVEL_ERROR,
                e.message ?: "Job interrupted",
                delegate.state(),
            )
        } catch (e: Exception) {
            jobLogService.append(
                jobId,
                LEVEL_ERROR,
                e.message ?: "Job failed",
                delegate.state(),
            )
        } finally {
            delegate.setRun(false)
            monitor.interrupt()
            try {
                monitor.join(1000)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }

            val finalState = delegate.state()
            when {
                finalState?.contains("error", ignoreCase = true) == true ->
                    jobLogService.append(jobId, LEVEL_ERROR, finalState, finalState)
                finalState?.startsWith("interrupted", ignoreCase = true) == true ->
                    jobLogService.append(jobId, LEVEL_ERROR, finalState, finalState)
                else ->
                    jobLogService.append(
                        jobId,
                        LEVEL_COMPLETE,
                        finalState ?: "Job completed",
                        finalState,
                    )
            }
        }
    }

    companion object {
        const val LEVEL_START = "START"
        const val LEVEL_RUN = "RUN"
        const val LEVEL_ERROR = "ERROR"
        const val LEVEL_COMPLETE = "COMPLETE"
    }
}
