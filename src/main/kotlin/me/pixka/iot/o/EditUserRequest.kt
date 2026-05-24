package me.pixka.iot.o

data class EditUserRequest(
    val id: Long,
    val username: String? = null,
    val role: String? = null,
    val enabled: Boolean? = null,
)
