package me.pixka.iot.c

import me.pixka.iot.d.Job
import me.pixka.iot.o.CheckinRequest
import me.pixka.iot.o.JobImportRecord
import me.pixka.iot.o.JobImportResult
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.JobImportService
import me.pixka.iot.s.JobService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue

@RestController
@RequestMapping("/rest/iot/job")
class JobControl(
    private val service: JobService,
    private val importService: JobImportService,
) {
    private val objectMapper = jacksonObjectMapper()

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody job: Job): Job = try {
        service.save(job)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody job: Job): Job =
        service.edit(job) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found")

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): Job =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found")

    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<Job> = service.all()

    @CrossOrigin
    @PostMapping("/sn")
    fun search(@RequestBody option: SearchOption): List<Job> =
        service.search(option.search ?: "", option.page, option.limit)

    @CrossOrigin
    @GetMapping("/bydevice/{deviceId}")
    fun byDevice(
        @PathVariable deviceId: Long,
        @RequestParam(required = false) page: Long?,
        @RequestParam(required = false) limit: Long?,
    ): List<Job> = service.findByDevice(deviceId, page, limit)

    @CrossOrigin
    @GetMapping("/bydevice/{deviceId}/enabled")
    fun enabledByDevice(@PathVariable deviceId: Long): List<Job> =
        service.findEnabledByDevice(deviceId)

    @CrossOrigin
    @GetMapping("/load")
    fun loadByMac(@RequestParam mac: String): List<Job> = loadJobs(mac)

    @CrossOrigin
    @GetMapping("/load/{mac}")
    fun loadByMacPath(@PathVariable mac: String): List<Job> = loadJobs(mac)

    @CrossOrigin
    @PostMapping("/load")
    fun loadByMacPost(@RequestBody request: CheckinRequest): List<Job> {
        val mac = request.mac?.takeIf { it.isNotBlank() }
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "mac is required")
        return loadJobs(mac)
    }

    @CrossOrigin
    @GetMapping("/lists/{mac}")
    fun lists(@PathVariable mac: String): List<Job> = loadJobs(mac)

    private fun loadJobs(mac: String): List<Job> = try {
        service.findByMac(mac)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.NOT_FOUND, e.message)
    }

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found")
        }
    }

    @CrossOrigin
    @GetMapping("/export")
    fun export(@RequestParam(required = false) deviceId: Long?): List<JobImportRecord> =
        importService.export(deviceId)

    @CrossOrigin
    @PostMapping("/import")
    fun import(
        @RequestBody records: List<JobImportRecord>,
        @RequestParam(required = false, defaultValue = "true") updateExisting: Boolean,
    ): JobImportResult = importService.import(records, updateExisting)

    @CrossOrigin
    @PostMapping("/import/file")
    fun importFile(
        @RequestParam("file") file: MultipartFile,
        @RequestParam(required = false, defaultValue = "true") updateExisting: Boolean,
    ): JobImportResult {
        if (file.isEmpty) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty")
        }
        return try {
            val records = objectMapper.readValue<List<JobImportRecord>>(file.inputStream)
            importService.import(records, updateExisting)
        } catch (e: Exception) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid import file: ${e.message}")
        }
    }
}
