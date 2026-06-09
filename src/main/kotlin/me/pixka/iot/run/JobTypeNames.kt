package me.pixka.iot.run

internal object JobTypeNames {
    fun normalize(name: String?): String? =
        name?.trim()?.lowercase()?.replace(Regex("\\s+"), "")

    fun matches(name: String?, vararg accepted: String): Boolean {
        val normalized = normalize(name) ?: return false
        return accepted.any { normalize(it) == normalized }
    }
}
