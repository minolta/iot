package me.pixka.iot.o

import com.fasterxml.jackson.annotation.JsonFormat
import java.util.Date

data class ServerTimeResponse(
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", timezone = "UTC")
    val now: Date,
)
