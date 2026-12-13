package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobType
import me.pixka.iot.o.JobImportRecord
import me.pixka.iot.r.JobRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock

class JobImportServiceTest {

    private lateinit var jobService: JobService
    private lateinit var jobRepository: JobRepository
    private lateinit var deviceService: DeviceService
    private lateinit var jobTypeService: JobTypeService
    private lateinit var jobGroupService: JobGroupService
    private lateinit var importService: JobImportService

    @BeforeEach
    fun setUp() {
        jobService = mock(JobService::class.java)
        jobRepository = mock(JobRepository::class.java)
        deviceService = mock(DeviceService::class.java)
        jobTypeService = mock(JobTypeService::class.java)
        jobGroupService = mock(JobGroupService::class.java)

        importService = JobImportService(
            jobService,
            jobRepository,
            deviceService,
            jobTypeService,
            jobGroupService,
        )
    }

    private fun <T> anyObject(): T {
        any<T>()
        @Suppress("UNCHECKED_CAST")
        return null as T
    }

    @Test
    fun `import creates missing device and jobtype when device_id and jobtype_id are supplied`() {
        val record = JobImportRecord().apply {
            name = "Test Job"
            device_id = 3L
            jobtype_id = 1L
        }

        val createdDevice = Device(name = "Device 3", mac = "DEV_3", code = "DEV_3").apply { id = 3L }
        val createdJobType = JobType(name = "JobType 1").apply { id = 1L }
        val savedJob = Job(name = "Test Job", device = createdDevice, jobtype = createdJobType)

        `when`(deviceService.find(3L)).thenReturn(null)
        `when`(deviceService.save(anyObject())).thenReturn(createdDevice)
        `when`(jobTypeService.find(1L)).thenReturn(null)
        `when`(jobTypeService.ensureJobType("JobType 1", null)).thenReturn(createdJobType)
        `when`(jobRepository.findByDevice_idAndNameIgnoreCase(3L, "Test Job")).thenReturn(null)
        `when`(jobService.save(anyObject())).thenReturn(savedJob)

        val result = importService.import(listOf(record))

        assertEquals(1, result.created)
        assertEquals(0, result.errors.size)
        assertEquals(1, result.jobs.size)
    }
}
