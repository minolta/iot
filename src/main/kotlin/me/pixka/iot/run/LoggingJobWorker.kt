package me.pixka.iot.run

import java.util.Date
import java.util.concurrent.TimeUnit
import me.pixka.iot.d.Job
import me.pixka.iot.s.JobLogService

/**
 * Persists START / RUN / ERROR / COMPLETE entries when [Job.enable_logs] is true.
 */
class LoggingJobWorker(
    private val delegate: JobRunInterface,
    private val jobLogService: JobLogService,
) : JobRunInterface {
    @Volatile
    private var runId: String? = null

    @Volatile
    private var workerFinished: Boolean = false

    override fun getJobId(): Long = delegate.getJobId()

    override fun getJob(): Job = delegate.getJob()

    override fun runStatus(): Boolean = delegate.runStatus()

    override fun setRun(running: Boolean) {
        delegate.setRun(running)
    }

    override fun state(): String? = delegate.state()

    override fun startRun(): Date? = delegate.startRun()

    override fun setRunId(runId: String?) {
        this.runId = runId
        delegate.setRunId(runId)
    }

    override fun getRunId(): String? = runId ?: delegate.getRunId()

    private fun resolveRunId(fallbackRunId: String? = null): String? {
        return getRunId()?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackRunId?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun withRunId(message: String, fallbackRunId: String? = null): String {
        val activeId = resolveRunId(fallbackRunId)
        return if (activeId == null) message else "[runId=$activeId] $message"
    }

    private fun appendLog(
        jobId: Long,
        level: String,
        message: String,
        state: String?,
        fallbackRunId: String? = null,
    ) {
        jobLogService.append(jobId, level, withRunId(message, fallbackRunId), state)
    }

    override fun run() {
        val job = delegate.getJob()
        if (job.enable_logs != true) {
            delegate.run()
            return
        }

        val jobId = job.id
        val capturedRunId = resolveRunId()
        workerFinished = false

        appendLog(jobId, LEVEL_START, "Job started", null, capturedRunId)
        var lastLoggedState: String? = null
        val monitor = Thread(
            {
                while (!workerFinished && !Thread.currentThread().isInterrupted) {
                    val currentState = delegate.state()
                    if (!currentState.isNullOrBlank() && currentState != lastLoggedState) {
                        appendLog(jobId, LEVEL_RUN, currentState, currentState, capturedRunId)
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
            appendLog(
                jobId,
                LEVEL_ERROR,
                e.message ?: "Job interrupted",
                delegate.state(),
                capturedRunId,
            )
        } catch (e: Exception) {
            appendLog(
                jobId,
                LEVEL_ERROR,
                e.message ?: "Job failed",
                delegate.state(),
                capturedRunId,
            )
        } finally {
            workerFinished = true
            monitor.interrupt()
            try {
                monitor.join(1000)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }

            val finalState = delegate.state()
            when {
                finalState?.contains("error", ignoreCase = true) == true ->
                    appendLog(jobId, LEVEL_ERROR, finalState, finalState, capturedRunId)
                finalState?.startsWith("interrupted", ignoreCase = true) == true ->
                    appendLog(jobId, LEVEL_ERROR, finalState, finalState, capturedRunId)
                else ->
                    appendLog(
                        jobId,
                        LEVEL_COMPLETE,
                        finalState ?: "Job completed",
                        finalState,
                        capturedRunId,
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