package me.pixka.iot.c

import me.pixka.iot.d.JobPump
import me.pixka.iot.s.JobPumpService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/rest/iot/jobpump")
class JobPumpControl(private val service: JobPumpService) {

    @CrossOrigin
    @GetMapping("/list/{jobId}")
    fun list(@PathVariable jobId: Long): List<JobPump> = service.findByJobId(jobId)

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): JobPump =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job pump not found")

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody pump: JobPump): JobPump = try {
        service.save(pump)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody pump: JobPump): JobPump =
        service.edit(pump) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job pump not found")

    @CrossOrigin
    @PostMapping("/save/{jobId}")
    fun saveAll(@PathVariable jobId: Long, @RequestBody pumps: List<JobPump>): List<JobPump> = try {
        service.replaceForJob(jobId, pumps)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job pump not found")
        }
    }
}
