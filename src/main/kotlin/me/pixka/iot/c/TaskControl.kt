package me.pixka.iot.c

import me.pixka.iot.o.KillTaskResponse
import me.pixka.iot.o.RunningTasksResponse
import me.pixka.iot.s.TaskService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/rest/iot/task")
class TaskControl(private val service: TaskService) {

    @CrossOrigin
    @GetMapping("/running")
    fun running(@RequestParam(required = false) jobType: String?): RunningTasksResponse =
        service.runningTasksResponse(jobType)

    @CrossOrigin
    @PostMapping("/kill/{jobId}")
    fun kill(@PathVariable jobId: Long): KillTaskResponse {
        if (!service.kill(jobId)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Running task not found for job $jobId")
        }
        return KillTaskResponse(jobId = jobId, killed = true)
    }
}
