package me.pixka.iot.c

import me.pixka.iot.d.JobGroup
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.JobGroupService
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
@RequestMapping("/rest/iot/jobgroup")
class JobGroupControl(private val service: JobGroupService) {

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody jobGroup: JobGroup): JobGroup = service.save(jobGroup)

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody jobGroup: JobGroup): JobGroup =
        service.edit(jobGroup) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "JobGroup not found")

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): JobGroup =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "JobGroup not found")

    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<JobGroup> = service.all()

    @CrossOrigin
    @PostMapping("/sn")
    fun search(@RequestBody option: SearchOption): List<JobGroup> =
        service.search(option.search ?: "", option.page, option.limit)

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "JobGroup not found")
        }
    }
}
