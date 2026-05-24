package me.pixka.iot.c

import me.pixka.iot.o.AdminResetPasswordRequest
import me.pixka.iot.o.CreateUserRequest
import me.pixka.iot.o.EditUserRequest
import me.pixka.iot.o.UserDto
import me.pixka.iot.s.UserService
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/rest/iot/user")
@PreAuthorize("hasRole('ADMIN')")
class UserControl(
    private val userService: UserService,
) {
    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<UserDto> = userService.list()

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): UserDto = userService.get(id)

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody request: CreateUserRequest): UserDto = userService.create(request)

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody request: EditUserRequest,
    ): UserDto {
        val actorUsername = jwt.subject ?: error("Invalid token")
        return userService.edit(actorUsername, request)
    }

    @CrossOrigin
    @PostMapping("/disable/{id}")
    fun disable(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: Long,
    ): UserDto {
        val actorUsername = jwt.subject ?: error("Invalid token")
        return userService.setEnabled(actorUsername, id, enabled = false)
    }

    @CrossOrigin
    @PostMapping("/enable/{id}")
    fun enable(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: Long,
    ): UserDto {
        val actorUsername = jwt.subject ?: error("Invalid token")
        return userService.setEnabled(actorUsername, id, enabled = true)
    }

    @CrossOrigin
    @PostMapping("/reset-password")
    fun resetPassword(@RequestBody request: AdminResetPasswordRequest): UserDto =
        userService.resetPassword(request)
}
