package me.pixka.iot.s

import me.pixka.iot.config.JobLogProperties
import me.pixka.iot.d.Job
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Date

class JobLogServiceTest {

    private val service = JobLogService(
        jobResolver = JobResolver { id: Long ->
            when (id) {
                1L -> Job(id = 1, enable_logs = true)
                2L -> Job(id = 2, enable_logs = false)
                else -> null
            }
        },
        properties = JobLogProperties(),
        systemConfigService = SystemConfigService(),
    )

    @Test
    fun `append stores log in memory when enable_logs true`() {
        val entry = service.append(1L, "run", "reading sensor", "runtime 5s")

        assertEquals(1L, entry?.job_id)
        assertEquals("RUN", entry?.level)
        assertEquals("reading sensor", entry?.message)
        assertEquals("runtime 5s", entry?.state)
        assertEquals(entry, service.find(entry!!.id))
        assertEquals(1, service.findByJob(1L, 0, 10).size)
    }

    @Test
    fun `append skipped when enable_logs false`() {
        assertNull(service.append(2L, "start", "Job started"))
        assertTrue(service.findByJob(2L, 0, 10).isEmpty())
    }

    @Test
    fun `deleteByJobId clears in-memory logs`() {
        service.append(1L, "start", "Job started")
        service.append(1L, "complete", "Job completed")

        service.deleteByJobId(1L)

        assertTrue(service.findByJob(1L, 0, 10).isEmpty())
        assertEquals(0L, service.count(1L, "", null, null, null).total)
    }

    @Test
    fun `search filters by level`() {
        service.append(1L, "run", "phase 1")
        service.append(1L, "error", "device offline")

        val results = service.search(1L, "", "ERROR", 0, 10)

        assertEquals(1, results.size)
        assertEquals("ERROR", results.first().level)
    }

    @Test
    fun `append drops oldest entries when per-job limit reached`() {
        val limited = JobLogService(
            jobResolver = JobResolver { id: Long ->
                when (id) {
                    1L -> Job(id = 1, enable_logs = true)
                    else -> null
                }
            },
            properties = JobLogProperties(maxPerJob = 3, maxTotal = 10),
            systemConfigService = SystemConfigService(),
        )

        val first = limited.append(1L, "run", "one")!!
        limited.append(1L, "run", "two")
        limited.append(1L, "run", "three")
        limited.append(1L, "run", "four")

        val logs = limited.findByJob(1L, 0, 10)
        val messages = logs.mapNotNull { it.message }.toSet()
        assertEquals(3, logs.size)
        assertEquals(setOf("two", "three", "four"), messages)
        assertNull(limited.find(first.id))
    }

    @Test
    fun `deleteByDateRange removes only matching entries`() {
        val first = service.append(1L, "run", "first")!!
        Thread.sleep(5)
        val second = service.append(1L, "run", "second")!!
        val start = first.logtime!!
        val middle = Date((start.time + second.logtime!!.time) / 2)

        val deleted = service.deleteByJobAndDateRange(1L, start, middle)

        assertEquals(1, deleted)
        assertEquals(1, service.findByJob(1L, 0, 10).size)
        assertEquals("second", service.findByJob(1L, 0, 10).first().message)
    }

    @Test
    fun `append drops oldest entries when custom per-job limit is set`() {
        val limited = JobLogService(
            jobResolver = JobResolver { id: Long ->
                when (id) {
                    1L -> Job(id = 1, enable_logs = true, max_logs = 2)
                    else -> null
                }
            },
            properties = JobLogProperties(maxPerJob = 10, maxTotal = 20),
            systemConfigService = SystemConfigService(),
        )

        val first = limited.append(1L, "run", "one")!!
        limited.append(1L, "run", "two")
        limited.append(1L, "run", "three")

        val logs = limited.findByJob(1L, 0, 10)
        val messages = logs.mapNotNull { it.message }.toSet()
        assertEquals(2, logs.size)
        assertEquals(setOf("two", "three"), messages)
        assertNull(limited.find(first.id))
    }
}
