package me.pixka.iot.c

import me.pixka.iot.d.JobLog
import me.pixka.iot.o.JobLogCountResult
import me.pixka.iot.o.JobLogDeleteResult
import me.pixka.iot.o.JobLogSearchOption
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.JobLogService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/rest/iot/joblog")
class JobLogControl(private val service: JobLogService) {

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): JobLog =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job log not found")

    @CrossOrigin
    @GetMapping("/byjob/{jobId}")
    fun byJob(
        @PathVariable jobId: Long,
        @RequestParam(required = false) page: Long?,
        @RequestParam(required = false) limit: Long?,
    ): List<JobLog> = service.findByJob(jobId, page, limit)

    @CrossOrigin
    @PostMapping("/bydate")
    fun byDate(@RequestBody option: SearchOption): List<JobLog> {
        val jobId = option.id ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Job id required")
        val start = option.s ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Start date required")
        val end = option.e ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "End date required")
        return service.findByJobAndDateRange(jobId, start, end)
    }

    @CrossOrigin
    @PostMapping("/sn")
    fun search(@RequestBody option: JobLogSearchOption): List<JobLog> =
        service.search(
            jobId = option.jobId ?: option.id?.takeIf { it > 0 },
            search = option.search ?: "",
            level = option.level,
            page = option.page,
            limit = option.limit,
        )

    @CrossOrigin
    @PostMapping("/count")
    fun count(@RequestBody option: JobLogSearchOption): JobLogCountResult {
        val jobId = option.jobId ?: option.id?.takeIf { it > 0 }
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Job id required")
        return service.count(
            jobId = jobId,
            search = option.search ?: "",
            level = option.level,
            start = option.s,
            end = option.e,
        )
    }

    @CrossOrigin
    @PostMapping("/delete/bydate")
    fun deleteByDate(@RequestBody option: SearchOption): JobLogDeleteResult {
        val jobId = option.id ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Job id required")
        val start = option.s ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Start date required")
        val end = option.e ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "End date required")
        return try {
            JobLogDeleteResult(deleted = service.deleteByJobAndDateRange(jobId, start, end))
        } catch (e: IllegalArgumentException) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
        }
    }
}
