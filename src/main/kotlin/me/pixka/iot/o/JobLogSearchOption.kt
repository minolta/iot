package me.pixka.iot.o

import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.util.Date

@JsonIgnoreProperties(ignoreUnknown = true)
data class JobLogSearchOption(
    val search: String? = "",
    val limit: Long? = null,
    val page: Long? = null,
    val id: Long? = null,
    val jobId: Long? = null,
    val level: String? = null,
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.sss'Z'")
    val s: Date? = null,
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.sss'Z'")
    val e: Date? = null,
)
