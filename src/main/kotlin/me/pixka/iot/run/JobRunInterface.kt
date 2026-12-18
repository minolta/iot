package me.pixka.iot.run

import me.pixka.iot.d.Job
import java.util.Date

interface JobRunInterface : Runnable {
    fun getJobId(): Long
    fun getJob(): Job
    fun runStatus(): Boolean
    fun setRun(running: Boolean)
    fun state(): String?
    fun startRun(): Date?
    fun setRunId(runId: String?) {}
    fun getRunId(): String? = null
}
