package me.pixka.iot.s

import me.pixka.iot.d.SystemConfig
import me.pixka.iot.r.SystemConfigRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service

@Service
class SystemConfigService(private val repo: SystemConfigRepository? = null) {

    fun save(config: SystemConfig): SystemConfig = repo?.saveAndFlush(config) ?: config

    fun find(id: Long): SystemConfig? = repo?.findById(id)?.orElse(null)

    fun findByCfgKey(cfgKey: String): SystemConfig? = repo?.findByCfgKey(cfgKey)

    fun all(): List<SystemConfig> = repo?.findAll() ?: emptyList()

    fun delete(id: Long): Boolean {
        if (repo == null || !repo.existsById(id)) {
            return false
        }
        repo.deleteById(id)
        return true
    }

    fun search(search: String, page: Long?, limit: Long?): List<SystemConfig> {
        if (repo == null) return emptyList()
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.search(search, PageRequest.of(pageNumber.toInt(), pageSize.toInt()))
    }

    fun edit(config: SystemConfig): SystemConfig? {
        val existing = find(config.id) ?: return null
        existing.cfg_key = config.cfg_key
        existing.cfg_value = config.cfg_value
        existing.description = config.description
        return save(existing)
    }

    fun getString(key: String, default: String): String {
        val config = findByCfgKey(key) ?: return default
        return config.cfg_value ?: default
    }

    fun getInt(key: String, default: Int): Int {
        val valueStr = getString(key, default.toString())
        return valueStr.toIntOrNull() ?: default
    }
}
