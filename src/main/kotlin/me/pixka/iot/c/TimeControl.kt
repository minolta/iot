package me.pixka.iot.c

import me.pixka.iot.o.ServerTimeResponse
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.Date

@RestController
@RequestMapping("/rest/iot/time")
class TimeControl {

    @CrossOrigin
    @GetMapping("/now")
    fun now(): ServerTimeResponse = ServerTimeResponse(now = Date())
}
