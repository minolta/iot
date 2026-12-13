package me.pixka.iot.s

import me.pixka.iot.config.SecurityProperties
import me.pixka.iot.d.AppUser
import me.pixka.iot.o.ChangePasswordRequest
import me.pixka.iot.o.CurrentUserResponse
import me.pixka.iot.o.TokenResponse
import me.pixka.iot.r.AppUserRepository
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.time.Instant

@Service
class AuthService(
    private val authenticationManager: AuthenticationManager,
    private val jwtEncoder: JwtEncoder,
    private val appUserRepository: AppUserRepository,
    private val passwordEncoder: PasswordEncoder,
    private val securityProperties: SecurityProperties,
) {
    fun login(username: String, password: String, rememberMe: Boolean = false): TokenResponse {
        val trimmedUsername = username.trim()
        if (trimmedUsername.isEmpty() || password.isEmpty()) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Username and password are required")
        }
        return try {
            val authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken(trimmedUsername, password),
            )
            createTokenResponse(authentication.name, rememberMe)
        } catch (_: Exception) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password")
        }
    }

    fun currentUser(jwt: Jwt): CurrentUserResponse {
        val username = jwt.subject
            ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid token")
        val appUser = appUserRepository.findByUsername(username)
            ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found")
        return CurrentUserResponse(
            id = appUser.id,
            username = appUser.username,
            role = appUser.role.trim().uppercase().removePrefix("ROLE_"),
        )
    }

    @Transactional
    fun changePassword(username: String, request: ChangePasswordRequest) {
        if (request.currentPassword.isEmpty() || request.newPassword.isEmpty()) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Current and new password are required")
        }
        if (request.newPassword.length < 5) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "New password must be at least 5 characters")
        }
        if (request.currentPassword == request.newPassword) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "New password must differ from current password")
        }

        val appUser = appUserRepository.findByUsername(username)
            ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found")

        if (!passwordEncoder.matches(request.currentPassword, appUser.passwordHash)) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect")
        }

        appUser.passwordHash = passwordEncoder.encode(request.newPassword)!!
        appUserRepository.save(appUser)
    }

    fun createTokenResponse(username: String, rememberMe: Boolean = false): TokenResponse {
        val appUser = appUserRepository.findByUsername(username)
            ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found")
        val expiresIn = if (rememberMe) {
            securityProperties.jwt.rememberMeExpirationSeconds
        } else {
            securityProperties.jwt.expirationSeconds
        }
        val now = Instant.now()
        val role = appUser.role.trim().uppercase().removePrefix("ROLE_")
        val claims = JwtClaimsSet.builder()
            .issuer("iot-api")
            .subject(appUser.username)
            .issuedAt(now)
            .expiresAt(now.plusSeconds(expiresIn))
            .claim("scope", "openid")
            .claim("roles", listOf(role))
            .build()
        val jwt = jwtEncoder.encode(JwtEncoderParameters.from(claims))
        return TokenResponse(
            access_token = jwt.tokenValue,
            expires_in = expiresIn,
        )
    }

    @Transactional
    fun ensureAdminUser(username: String, password: String): AppUser {
        val trimmedUsername = username.trim()
        val encodedPassword = passwordEncoder.encode(password)!!
        val existing = appUserRepository.findByUsername(trimmedUsername)
        if (existing != null) {
            var changed = false
            if (!passwordEncoder.matches(password, existing.passwordHash)) {
                existing.passwordHash = encodedPassword
                changed = true
            }
            if (!existing.enabled) {
                existing.enabled = true
                changed = true
            }
            if (existing.role.trim().uppercase().removePrefix("ROLE_") != "ADMIN") {
                existing.role = "ADMIN"
                changed = true
            }
            return if (changed) appUserRepository.save(existing) else existing
        }
        return appUserRepository.save(
            AppUser(
                username = trimmedUsername,
                passwordHash = encodedPassword,
                role = "ADMIN",
                enabled = true,
            ),
        )
    }
}
