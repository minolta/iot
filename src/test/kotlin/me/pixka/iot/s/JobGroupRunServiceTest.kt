package me.pixka.iot.s

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobGroup
import me.pixka.iot.run.JobRunInterface
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Date

class JobGroupRunServiceTest {
    private val service = JobGroupRunService()

    @Test
    fun `job without group can always run`() {
        val running = listOf(runningWorker(1, groupId = 5))
        val job = Job(id = 2)

        assertTrue(service.canRunInGroup(job, running))
    }

    @Test
    fun `job without group can run while grouped job is active`() {
        val running = listOf(runningWorker(1, groupId = 5))
        val job = Job(id = 2, jobgroup_id = null)

        assertTrue(service.canRunInGroup(job, running))
    }

    @Test
    fun `job in same group waits for running group member`() {
        val running = listOf(runningWorker(1, groupId = 5))
        val job = Job(id = 2, jobgroup_id = 5)

        assertFalse(service.canRunInGroup(job, running))
    }

    @Test
    fun `job group id zero is treated as no group`() {
        val running = listOf(runningWorker(1, groupId = 5))
        val job = Job(id = 2, jobgroup = JobGroup(id = 0))

        assertTrue(service.canRunInGroup(job, running))
    }

    private fun runningWorker(jobId: Long, groupId: Long?): JobRunInterface =
        object : JobRunInterface {
            private val job = Job(id = jobId, jobgroup_id = groupId)

            override fun getJobId(): Long = jobId

            override fun getJob(): Job = job

            override fun runStatus(): Boolean = true

            override fun setRun(running: Boolean) = Unit

            override fun state(): String? = null

            override fun startRun(): Date? = null

            override fun run() = Unit
        }
}
