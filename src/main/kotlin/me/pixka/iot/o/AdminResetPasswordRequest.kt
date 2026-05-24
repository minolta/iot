package me.pixka.iot.o

data class AdminResetPasswordRequest(
    val id: Long,
    val newPassword: String,
)
