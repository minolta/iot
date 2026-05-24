package me.pixka.iot.o

data class UserDto(
    val id: Long,
    val username: String,
    val role: String,
    val enabled: Boolean,
)
