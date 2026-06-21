package me.pixka.iot.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "iot.fw")
data class FwProperties(
    /** Directory where firmware binaries are stored (e.g. appname.123). */
    val storageDir: String = "./data/fw",
)
