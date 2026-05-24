package me.pixka.iot.s

import me.pixka.iot.config.SecurityProperties
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

@Component
class AdminUserSeeder(
    private val authService: AuthService,
    private val securityProperties: SecurityProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    fun seedAdminUser() {
        if (!securityProperties.seedAdmin) {
            return
        }
        val username = securityProperties.admin.username.trim()
        val password = securityProperties.admin.password
        if (username.isEmpty() || password.isEmpty()) {
            log.warn("Admin user seed skipped: username or password is empty")
            return
        }
        authService.ensureAdminUser(username, password)
        log.info("Ensured admin user exists: {}", username)
    }
}
