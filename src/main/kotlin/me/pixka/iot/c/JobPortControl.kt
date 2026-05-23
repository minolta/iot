package me.pixka.iot.c

import me.pixka.iot.d.JobPort
import me.pixka.iot.s.JobPortService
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
@RequestMapping("/rest/iot/jobport")
class JobPortControl(private val service: JobPortService) {

    @CrossOrigin
    @GetMapping("/list/{jobId}")
    fun list(@PathVariable jobId: Long): List<JobPort> = service.findByJobId(jobId)

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): JobPort =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job port not found")

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody port: JobPort): JobPort = try {
        service.save(port)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody port: JobPort): JobPort =
        service.edit(port) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job port not found")

    @CrossOrigin
    @PostMapping("/save/{jobId}")
    fun saveAll(@PathVariable jobId: Long, @RequestBody ports: List<JobPort>): List<JobPort> = try {
        service.replaceForJob(jobId, ports)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job port not found")
        }
    }
}
