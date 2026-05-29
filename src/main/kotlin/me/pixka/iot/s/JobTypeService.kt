package me.pixka.iot.s

import me.pixka.iot.d.JobType
import me.pixka.iot.r.JobTypeRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service

@Service
class JobTypeService(private val repo: JobTypeRepository) {

    fun save(jobType: JobType): JobType = repo.saveAndFlush(jobType)

    fun find(id: Long): JobType? = repo.findById(id).orElse(null)

    fun findByName(name: String): JobType? = repo.findByName(name)

    fun all(): List<JobType> = repo.findAll()

    fun delete(id: Long): Boolean {
        if (!repo.existsById(id)) {
            return false
        }
        repo.deleteById(id)
        return true
    }

    fun search(search: String, page: Long?, limit: Long?): List<JobType> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.search(search, PageRequest.of(pageNumber.toInt(), pageSize.toInt()))
    }

    fun edit(jobType: JobType): JobType? {
        val existing = find(jobType.id) ?: return null
        existing.name = jobType.name
        existing.description = jobType.description
        return save(existing)
    }

    fun ensureJobType(name: String, description: String? = null): JobType {
        val trimmed = name.trim()
        findByName(trimmed)?.let { return it }
        return save(JobType(name = trimmed, description = description))
    }
}
