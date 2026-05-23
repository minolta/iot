package me.pixka.iot.o

data class KillTaskResponse(
    val jobId: Long,
    val killed: Boolean,
)
