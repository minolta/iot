package me.pixka.iot.c

import me.pixka.iot.d.JobSensor
import me.pixka.iot.s.JobSensorService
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
@RequestMapping("/rest/iot/jobsensor")
class JobSensorControl(private val service: JobSensorService) {

    @CrossOrigin
    @GetMapping("/list/{jobId}")
    fun list(@PathVariable jobId: Long): List<JobSensor> = service.findByJobId(jobId)

    @CrossOrigin
    @GetMapping("/bydevice/{mac}")
    fun byDevice(@PathVariable mac: String): List<JobSensor> = try {
        service.findByJobDeviceMac(mac)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.NOT_FOUND, e.message)
    }

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): JobSensor =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job sensor not found")

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody sensor: JobSensor): JobSensor = try {
        service.save(sensor)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody sensor: JobSensor): JobSensor =
        service.edit(sensor) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job sensor not found")

    @CrossOrigin
    @PostMapping("/save/{jobId}")
    fun saveAll(@PathVariable jobId: Long, @RequestBody sensors: List<JobSensor>): List<JobSensor> = try {
        service.replaceForJob(jobId, sensors)
    } catch (e: IllegalArgumentException) {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, e.message)
    }

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Job sensor not found")
        }
    }
}
