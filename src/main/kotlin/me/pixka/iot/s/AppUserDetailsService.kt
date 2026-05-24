package me.pixka.iot.s

import me.pixka.iot.r.AppUserRepository
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.stereotype.Service

@Service
class AppUserDetailsService(
    private val appUserRepository: AppUserRepository,
) : UserDetailsService {
    override fun loadUserByUsername(username: String): UserDetails {
        val appUser = appUserRepository.findByUsername(username.trim())
            ?: throw UsernameNotFoundException("User not found: $username")
        val role = appUser.role.trim().uppercase().removePrefix("ROLE_")
        return User.builder()
            .username(appUser.username)
            .password(appUser.passwordHash)
            .authorities(SimpleGrantedAuthority("ROLE_$role"))
            .disabled(!appUser.enabled)
            .build()
    }
}
