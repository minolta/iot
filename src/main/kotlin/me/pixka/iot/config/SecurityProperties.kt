package me.pixka.iot.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "iot.security")
data class SecurityProperties(
    val jwt: JwtProperties = JwtProperties(),
    val seedAdmin: Boolean = true,
    val admin: AdminSeedProperties = AdminSeedProperties(),
)

data class JwtProperties(
    val secret: String = "",
    val expirationSeconds: Long = 2_592_000,
    val rememberMeExpirationSeconds: Long = 31_536_000,
)

data class AdminSeedProperties(
    val username: String = "admin",
    val password: String = "admin",
)
