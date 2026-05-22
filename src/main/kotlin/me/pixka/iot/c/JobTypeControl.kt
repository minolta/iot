package me.pixka.iot.c

import me.pixka.iot.d.JobType
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.JobTypeService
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
@RequestMapping("/rest/iot/jobtype")
class JobTypeControl(private val service: JobTypeService) {

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody jobType: JobType): JobType = service.save(jobType)

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody jobType: JobType): JobType =
        service.edit(jobType) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "JobType not found")

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): JobType =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "JobType not found")

    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<JobType> = service.all()

    @CrossOrigin
    @PostMapping("/sn")
    fun search(@RequestBody option: SearchOption): List<JobType> =
        service.search(option.search ?: "", option.page, option.limit)

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "JobType not found")
        }
    }
}
