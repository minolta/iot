package me.pixka.iot.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "iot.job-log")
data class JobLogProperties(
    /** Max in-memory log entries kept per job; oldest entries are dropped first. */
    val maxPerJob: Int = 2000,
    /** Max in-memory log entries across all jobs; oldest entries are dropped first. */
    val maxTotal: Int = 20_000,
)
