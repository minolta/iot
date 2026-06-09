package me.pixka.iot.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "iot.schedule")
data class ScheduleProperties(
    /**
     * IANA timezone for daily job windows (stimes/etimes), e.g. Asia/Bangkok.
     * Empty uses the JVM default (often UTC in Docker).
     */
    val timezone: String? = null,
)
