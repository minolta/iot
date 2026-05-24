package me.pixka.iot.o

data class ChangePasswordRequest(
    val currentPassword: String,
    val newPassword: String,
)
