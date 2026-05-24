package me.pixka.iot.s

import me.pixka.iot.d.AppUser
import me.pixka.iot.o.AdminResetPasswordRequest
import me.pixka.iot.o.CreateUserRequest
import me.pixka.iot.o.EditUserRequest
import me.pixka.iot.o.UserDto
import me.pixka.iot.r.AppUserRepository
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

@Service
class UserService(
    private val appUserRepository: AppUserRepository,
    private val passwordEncoder: PasswordEncoder,
) {
    fun list(): List<UserDto> =
        appUserRepository.findAll()
            .sortedBy { it.username.lowercase() }
            .map { toDto(it) }

    fun get(id: Long): UserDto {
        val user = findUser(id)
        return toDto(user)
    }

    @Transactional
    fun create(request: CreateUserRequest): UserDto {
        val username = request.username.trim()
        validateUsername(username)
        validatePassword(request.password)
        val role = normalizeRole(request.role)

        if (appUserRepository.existsByUsername(username)) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Username already exists")
        }

        val user = AppUser(
            username = username,
            passwordHash = passwordEncoder.encode(request.password)!!,
            role = role,
            enabled = true,
        )
        return toDto(appUserRepository.save(user))
    }

    @Transactional
    fun edit(actorUsername: String, request: EditUserRequest): UserDto {
        val user = findUser(request.id)
        val nextUsername = request.username?.trim()?.takeIf { it.isNotEmpty() } ?: user.username
        val nextRole = request.role?.let { normalizeRole(it) } ?: user.role
        val nextEnabled = request.enabled ?: user.enabled

        validateUsername(nextUsername)
        if (!nextUsername.equals(user.username, ignoreCase = true) &&
            appUserRepository.existsByUsername(nextUsername)
        ) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Username already exists")
        }

        if (user.username.equals(actorUsername, ignoreCase = true)) {
            if (!nextEnabled) {
                throw ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot disable your own account")
            }
            if (!nextRole.equals("ADMIN", ignoreCase = true)) {
                throw ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot change your own role")
            }
        }

        if (user.enabled && user.role.equals("ADMIN", ignoreCase = true)) {
            val becomingNonAdmin = !nextRole.equals("ADMIN", ignoreCase = true)
            val becomingDisabled = !nextEnabled
            if (becomingNonAdmin || becomingDisabled) {
                ensureAnotherEnabledAdmin(user.id)
            }
        }

        user.username = nextUsername
        user.role = nextRole
        user.enabled = nextEnabled
        return toDto(appUserRepository.save(user))
    }

    @Transactional
    fun setEnabled(actorUsername: String, id: Long, enabled: Boolean): UserDto {
        val user = findUser(id)
        if (user.username.equals(actorUsername, ignoreCase = true) && !enabled) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot disable your own account")
        }
        if (user.enabled && user.role.equals("ADMIN", ignoreCase = true) && !enabled) {
            ensureAnotherEnabledAdmin(user.id)
        }
        user.enabled = enabled
        return toDto(appUserRepository.save(user))
    }

    @Transactional
    fun resetPassword(request: AdminResetPasswordRequest): UserDto {
        validatePassword(request.newPassword)
        val user = findUser(request.id)
        user.passwordHash = passwordEncoder.encode(request.newPassword)!!
        return toDto(appUserRepository.save(user))
    }

    private fun findUser(id: Long): AppUser =
        appUserRepository.findById(id).orElse(null)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "User not found")

    private fun ensureAnotherEnabledAdmin(excludeId: Long) {
        val others = appUserRepository.findAll().any { user ->
            user.id != excludeId &&
                user.enabled &&
                user.role.trim().uppercase().removePrefix("ROLE_") == "ADMIN"
        }
        if (!others) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one enabled admin user is required")
        }
    }

    private fun validateUsername(username: String) {
        if (username.length < 2) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Username must be at least 2 characters")
        }
    }

    private fun validatePassword(password: String) {
        if (password.length < 5) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 5 characters")
        }
    }

    private fun normalizeRole(role: String): String {
        val normalized = role.trim().uppercase().removePrefix("ROLE_")
        if (normalized !in ALLOWED_ROLES) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Role must be ADMIN or USER")
        }
        return normalized
    }

    private fun toDto(user: AppUser): UserDto =
        UserDto(
            id = user.id,
            username = user.username,
            role = user.role.trim().uppercase().removePrefix("ROLE_"),
            enabled = user.enabled,
        )

    companion object {
        private val ALLOWED_ROLES = setOf("ADMIN", "USER")
    }
}
