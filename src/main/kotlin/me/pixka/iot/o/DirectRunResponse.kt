package me.pixka.iot.o

data class DirectRunResponse(
    val jobId: Long,
    val started: Boolean,
    val message: String? = null,
)
