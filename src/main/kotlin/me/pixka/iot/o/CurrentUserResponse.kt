package me.pixka.iot.o

data class CurrentUserResponse(
    val id: Long,
    val username: String,
    val role: String,
)
