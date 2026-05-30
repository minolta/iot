package me.pixka.iot.s

import me.pixka.iot.d.JobLog
import me.pixka.iot.o.JobLogCountResult
import me.pixka.iot.r.JobLogRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Date

@Service
class JobLogService(
    private val repo: JobLogRepository,
    private val jobRepository: me.pixka.iot.r.JobRepository,
) {
    fun append(jobId: Long, level: String, message: String, state: String? = null): JobLog? {
        val job = jobRepository.findById(jobId).orElse(null) ?: return null
        if (job.enable_logs != true) {
            return null
        }
        val entry = JobLog(
            job = job,
            job_id = jobId,
            level = level.trim().uppercase(),
            message = message.trim().ifEmpty { level },
            state = state?.trim()?.takeIf { it.isNotEmpty() },
            logtime = Date(),
        )
        return repo.saveAndFlush(entry)
    }

    fun find(id: Long): JobLog? = repo.findById(id).orElse(null)

    fun findByJob(jobId: Long, page: Long?, limit: Long?): List<JobLog> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.findByJob_idOrderByLogtimeDesc(jobId, PageRequest.of(pageNumber.toInt(), pageSize.toInt()))
    }

    fun findByJobAndDateRange(jobId: Long, start: Date, end: Date): List<JobLog> =
        repo.findByJobAndDateRange(jobId, start, end)

    fun search(jobId: Long?, search: String, level: String?, page: Long?, limit: Long?): List<JobLog> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        val pageable = PageRequest.of(pageNumber.toInt(), pageSize.toInt())
        val trimmedLevel = level?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val trimmedSearch = search.trim()
        return when {
            trimmedLevel != null && trimmedSearch.isEmpty() ->
                repo.findByJobAndLevel(jobId, trimmedLevel, pageable)
            trimmedSearch.isNotEmpty() ->
                repo.search(jobId, trimmedSearch, pageable)
            else ->
                if (jobId != null) {
                    repo.findByJob_idOrderByLogtimeDesc(jobId, pageable)
                } else {
                    repo.findByJobAndLevel(null, null, pageable)
                }
        }
    }

    @Transactional
    fun deleteByJobId(jobId: Long) {
        repo.deleteByJob_id(jobId)
    }

    @Transactional
    fun deleteByJobAndDateRange(jobId: Long, start: Date, end: Date): Int {
        if (start.after(end)) {
            throw IllegalArgumentException("Start date must be before end date")
        }
        return repo.deleteByJobAndDateRange(jobId, start, end)
    }

    fun countByJobAndDateRange(jobId: Long, start: Date, end: Date): Long =
        repo.countByJob_idAndLogtimeGreaterThanEqualAndLogtimeLessThanEqual(jobId, start, end)

    fun count(jobId: Long, search: String, level: String?, start: Date?, end: Date?): JobLogCountResult {
        val total = repo.countByJob_id(jobId)
        val trimmedLevel = level?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val trimmedSearch = search.trim()
        val matching = when {
            start != null && end != null ->
                countByJobAndDateRange(jobId, start, end)
            trimmedLevel != null && trimmedSearch.isEmpty() ->
                repo.countByJob_idAndLevel(jobId, trimmedLevel)
            trimmedSearch.isNotEmpty() ->
                repo.countSearch(jobId, trimmedSearch)
            else -> total
        }
        return JobLogCountResult(total = total, matching = matching)
    }
}
