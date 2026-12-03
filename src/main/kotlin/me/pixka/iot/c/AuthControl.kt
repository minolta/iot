package me.pixka.iot.c

import me.pixka.iot.o.ChangePasswordRequest
import me.pixka.iot.o.CurrentUserResponse
import me.pixka.iot.o.LoginRequest
import me.pixka.iot.o.TokenResponse
import me.pixka.iot.s.AuthService
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/rest/iot/auth")
class AuthControl(
    private val authService: AuthService,
) {
    @CrossOrigin
    @PostMapping("/login")
    fun login(@RequestBody request: LoginRequest): TokenResponse =
        authService.login(request.username, request.password, request.rememberMe)

    @GetMapping("/me")
    fun me(@AuthenticationPrincipal jwt: Jwt): CurrentUserResponse =
        authService.currentUser(jwt)

    @PostMapping("/change-password")
    fun changePassword(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody request: ChangePasswordRequest,
    ) {
        val username = jwt.subject ?: error("Invalid token")
        authService.changePassword(username, request)
    }
}
