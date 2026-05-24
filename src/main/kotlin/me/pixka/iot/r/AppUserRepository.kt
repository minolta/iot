package me.pixka.iot.r

import me.pixka.iot.d.AppUser
import org.springframework.data.jpa.repository.JpaRepository

interface AppUserRepository : JpaRepository<AppUser, Long> {
    fun findByUsername(username: String): AppUser?

    fun existsByUsername(username: String): Boolean
}
