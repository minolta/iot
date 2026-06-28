package me.pixka.iot.config

import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.OrRequestMatcher
import org.springframework.util.AntPathMatcher
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import jakarta.servlet.http.HttpServletRequest
import javax.crypto.spec.SecretKeySpec

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
@EnableConfigurationProperties(
    SecurityProperties::class,
    CorsProperties::class,
    DeviceIpScanProperties::class,
    JobLogProperties::class,
    ScheduleProperties::class,
    FwProperties::class,
    DeviceHttpProperties::class,
)
class SecurityConfig(
    private val securityProperties: SecurityProperties,
    private val corsProperties: CorsProperties,
) {
    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    @Bean
    fun authenticationManager(config: AuthenticationConfiguration): AuthenticationManager =
        config.authenticationManager

    @Bean
    fun jwtDecoder(): JwtDecoder {
        val secretKey = secretKeySpec()
        return NimbusJwtDecoder.withSecretKey(secretKey).build()
    }

    @Bean
    fun jwtEncoder(): JwtEncoder =
        NimbusJwtEncoder.withSecretKey(secretKeySpec()).build()

    @Bean
    fun jwtAuthenticationConverter(): JwtAuthenticationConverter {
        val converter = JwtAuthenticationConverter()
        converter.setJwtGrantedAuthoritiesConverter { jwt ->
            val roles = jwt.getClaimAsStringList("roles") ?: emptyList()
            roles.map { role ->
                val normalized = role.trim().uppercase().removePrefix("ROLE_")
                SimpleGrantedAuthority("ROLE_$normalized")
            }
        }
        return converter
    }

    /** Device/public routes — no JWT filter (check-in, OTA firmware, login, time). */
    @Bean
    @Order(1)
    fun publicSecurityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .securityMatcher(publicPathMatcher())
            .csrf { it.disable() }
            .cors { it.configurationSource(corsConfigurationSource()) }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { it.anyRequest().permitAll() }
        return http.build()
    }

    private fun publicPathMatcher(): OrRequestMatcher {
        val builder = PathPatternRequestMatcher.withDefaults()
        return OrRequestMatcher(PUBLIC_PATHS.map { builder.matcher(it) })
    }

    @Bean
    @Order(2)
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .csrf { it.disable() }
            .cors { it.configurationSource(corsConfigurationSource()) }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { auth ->
                auth
                    .requestMatchers(*PUBLIC_PATHS).permitAll()
                    .requestMatchers("/h2-console/**").hasRole("ADMIN")
                    .requestMatchers("/rest/fw/upload").authenticated()
                    .requestMatchers("/rest/iot/**").authenticated()
                    .anyRequest().denyAll()
            }
            .oauth2ResourceServer { oauth2 ->
                oauth2.jwt { jwt ->
                    jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())
                }
                oauth2.bearerTokenResolver(publicBearerTokenResolver())
            }
            .headers { headers ->
                headers.frameOptions { it.sameOrigin() }
            }
        return http.build()
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val config = CorsConfiguration().apply {
            allowedOriginPatterns = corsProperties.allowedOriginPatterns
            allowedMethods = listOf("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
            allowedHeaders = listOf("*")
            allowCredentials = true
        }
        return UrlBasedCorsConfigurationSource().apply {
            registerCorsConfiguration("/**", config)
        }
    }

    private fun secretKeySpec(): SecretKeySpec {
        val secret = securityProperties.jwt.secret
        require(secret.length >= 32) { "iot.security.jwt.secret must be at least 32 characters" }
        return SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256")
    }

    /** Skip JWT parsing on device/public paths (avoids 401 when callers send stale Bearer tokens). */
    private fun publicBearerTokenResolver(): BearerTokenResolver {
        val pathMatcher = AntPathMatcher()
        val delegate = DefaultBearerTokenResolver()
        return BearerTokenResolver { request ->
            val path = requestPath(request)
            if (PUBLIC_PATHS.any { pathMatcher.match(it, path) }) null else delegate.resolve(request)
        }
    }

    private fun requestPath(request: HttpServletRequest): String {
        val servletPath = request.servletPath.orEmpty()
        val pathInfo = request.pathInfo.orEmpty()
        return (servletPath + pathInfo).ifEmpty {
            request.requestURI.removePrefix(request.contextPath)
        }
    }

    companion object {
        /** Ant patterns handled by [publicSecurityFilterChain] (no OAuth2 / JWT). Device OTA only — not upload. */
        val PUBLIC_PATHS: Array<String> = arrayOf(
            "/rest/iot/checkin",
            "/rest/iot/checkin/**",
            "/rest/iot/auth/login",
            "/rest/iot/time/**",
            "/rest/fw/update/**",
            "/rest/iot/fw/update/**",
            "/rest/fw/check/**",
            "/rest/fw/lastversion/**",
            "/rest/app/**",
            "/error",
        )
    }
}
