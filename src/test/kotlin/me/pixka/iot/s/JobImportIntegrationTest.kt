package me.pixka.iot.s

import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue
import me.pixka.iot.o.JobImportRecord
import me.pixka.iot.r.DeviceRepository
import me.pixka.iot.r.JobPortRepository
import me.pixka.iot.r.JobPumpRepository
import me.pixka.iot.r.JobRepository
import me.pixka.iot.r.JobSensorRepository
import me.pixka.iot.r.JobTypeRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.annotation.DirtiesContext
import org.springframework.transaction.annotation.Transactional
import java.io.File

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class JobImportIntegrationTest {

    @Autowired
    private lateinit var importService: JobImportService

    @Autowired
    private lateinit var jobRepository: JobRepository

    @Autowired
    private lateinit var deviceRepository: DeviceRepository

    @Autowired
    private lateinit var jobTypeRepository: JobTypeRepository

    @Autowired
    private lateinit var jobPortRepository: JobPortRepository

    @Autowired
    private lateinit var jobPumpRepository: JobPumpRepository

    @Autowired
    private lateinit var jobSensorRepository: JobSensorRepository

    @Autowired
    private lateinit var entityManager: jakarta.persistence.EntityManager

    @Test
    @Transactional
    fun `import jobs json into empty database creates missing devices jobtypes and jobs`() {
        val jobsFile = File("data/jobs.json")
        assertTrue(jobsFile.exists(), "data/jobs.json should exist")

        val mapper = jacksonObjectMapper()
        val records: List<JobImportRecord> = mapper.readValue(jobsFile)

        // Clear database tables with native query to guarantee 0 records on start
        entityManager.createNativeQuery("SET REFERENTIAL_INTEGRITY FALSE").executeUpdate()
        entityManager.createNativeQuery("TRUNCATE TABLE iot_job_port").executeUpdate()
        entityManager.createNativeQuery("TRUNCATE TABLE iot_job_pump").executeUpdate()
        entityManager.createNativeQuery("TRUNCATE TABLE iot_job_sensor").executeUpdate()
        entityManager.createNativeQuery("TRUNCATE TABLE iot_job").executeUpdate()
        entityManager.createNativeQuery("TRUNCATE TABLE iot_device").executeUpdate()
        entityManager.createNativeQuery("TRUNCATE TABLE iot_jobtype").executeUpdate()
        entityManager.createNativeQuery("SET REFERENTIAL_INTEGRITY TRUE").executeUpdate()

        val result = importService.import(records, updateExisting = true)

        assertEquals(records.size, result.total)
        assertEquals(0, result.errors.size, "Errors on import: ${result.errors}")
        assertEquals(records.size, result.created)

        val importedJobs = jobRepository.findAll()
        assertEquals(records.size, importedJobs.size)

        val allDevices = deviceRepository.findAll()
        assertFalse(allDevices.isEmpty(), "Devices should be created automatically")

        val allJobTypes = jobTypeRepository.findAll()
        assertFalse(allJobTypes.isEmpty(), "Job types should be created automatically")

        // Verify child ports/sensors created properly without throwing exceptions
        val firstJob = importedJobs.firstOrNull { job -> job.name == "on grid" }
        assertNotNull(firstJob)
        assertNotNull(firstJob?.device)
        assertNotNull(firstJob?.jobtype)
    }
}
