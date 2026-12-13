package me.pixka.iot.o

data class LoginRequest(
    val username: String,
    val password: String,
    val rememberMe: Boolean = false,
)
