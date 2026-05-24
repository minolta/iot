package me.pixka.iot.o

data class CreateUserRequest(
    val username: String,
    val password: String,
    val role: String = "USER",
)
