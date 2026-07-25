package me.pixka.iot.s

import me.pixka.iot.config.JobLogProperties
import me.pixka.iot.d.JobLog
import me.pixka.iot.o.JobLogCountResult
import org.springframework.stereotype.Service
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicLong

@Service
class JobLogService(
    private val jobResolver: JobResolver,
    private val properties: JobLogProperties,
    private val systemConfigService: SystemConfigService,
) {
    fun getMaxPerJob(): Int {
        return systemConfigService.getInt("joblog.max_per_job", properties.maxPerJob).coerceAtLeast(1)
    }

    fun getMaxTotal(): Int {
        val maxPerJobVal = getMaxPerJob()
        return systemConfigService.getInt("joblog.max_total", properties.maxTotal).coerceAtLeast(maxPerJobVal)
    }

    private val nextId = AtomicLong(1)
    private val logsById = ConcurrentHashMap<Long, JobLog>()
    private val logsByJob = ConcurrentHashMap<Long, ConcurrentLinkedDeque<JobLog>>()

    fun append(jobId: Long, level: String, message: String, state: String? = null): JobLog? {
        val job = jobResolver.resolve(jobId) ?: return null
        if (job.enable_logs != true) {
            return null
        }
        val entry = JobLog(
            id = nextId.getAndIncrement(),
            job = job,
            job_id = jobId,
            level = level.trim().uppercase(),
            message = message.trim().ifEmpty { level },
            state = state?.trim()?.takeIf { it.isNotEmpty() },
            logtime = Date(),
        )
        logsById[entry.id] = entry
        logsByJob.computeIfAbsent(jobId) { ConcurrentLinkedDeque() }.addLast(entry)
        val limit = (job.max_logs ?: getMaxPerJob()).coerceAtLeast(1)
        trimAfterAppend(jobId, limit)
        return entry
    }

    fun find(id: Long): JobLog? = logsById[id]

    fun findByJob(jobId: Long, page: Long?, limit: Long?): List<JobLog> =
        paginate(sortedDesc(logsByJob[jobId].orEmpty()), page, limit)

    fun findByJobAndDateRange(jobId: Long?, start: Date, end: Date): List<JobLog> =
        sortedDesc(filterEntries(jobId) { it.inDateRange(start, end) })

    fun search(jobId: Long?, search: String, level: String?, page: Long?, limit: Long?): List<JobLog> {
        val trimmedLevel = level?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val trimmedSearch = search.trim()
        val filtered = when {
            trimmedLevel != null && trimmedSearch.isEmpty() ->
                filterEntries(jobId) { it.matchesLevel(trimmedLevel) }
            trimmedSearch.isNotEmpty() ->
                filterEntries(jobId) { it.matchesSearch(trimmedSearch) }
            else -> filterEntries(jobId) { true }
        }
        return paginate(sortedDesc(filtered), page, limit)
    }

    fun deleteByJobId(jobId: Long) {
        logsByJob.remove(jobId)?.forEach { logsById.remove(it.id) }
    }

    fun deleteByJobAndDateRange(jobId: Long, start: Date, end: Date): Int {
        if (start.after(end)) {
            throw IllegalArgumentException("Start date must be before end date")
        }
        val jobLogs = logsByJob[jobId] ?: return 0
        val toRemove = jobLogs.filter { it.inDateRange(start, end) }
        toRemove.forEach { removeEntry(it) }
        if (jobLogs.isEmpty()) {
            logsByJob.remove(jobId, jobLogs)
        }
        return toRemove.size
    }

    fun countByJobAndDateRange(jobId: Long?, start: Date, end: Date): Long =
        filterEntries(jobId) { it.inDateRange(start, end) }.size.toLong()

    fun count(jobId: Long?, search: String, level: String?, start: Date?, end: Date?): JobLogCountResult {
        val total = if (jobId != null) {
            logsByJob[jobId]?.size?.toLong() ?: 0L
        } else {
            logsById.size.toLong()
        }
        val trimmedLevel = level?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val trimmedSearch = search.trim()
        val matching = when {
            start != null && end != null ->
                countByJobAndDateRange(jobId, start, end)
            trimmedLevel != null && trimmedSearch.isEmpty() ->
                filterEntries(jobId) { it.matchesLevel(trimmedLevel) }.size.toLong()
            trimmedSearch.isNotEmpty() ->
                filterEntries(jobId) { it.matchesSearch(trimmedSearch) }.size.toLong()
            else -> total
        }
        return JobLogCountResult(total = total, matching = matching)
    }

    private fun trimAfterAppend(jobId: Long, limit: Int) {
        val jobLogs = logsByJob[jobId] ?: return
        while (jobLogs.size > limit) {
            val removed = jobLogs.pollFirst() ?: break
            logsById.remove(removed.id)
        }
        val maxTotalVal = getMaxTotal()
        while (logsById.size > maxTotalVal) {
            evictOldest() ?: break
        }
    }

    private fun evictOldest(): JobLog? {
        var oldest: JobLog? = null
        for (deque in logsByJob.values) {
            val candidate = deque.peekFirst() ?: continue
            if (oldest == null || candidate.logtime!!.before(oldest.logtime)) {
                oldest = candidate
            }
        }
        oldest?.let { removeEntry(it) }
        return oldest
    }

    private fun removeEntry(entry: JobLog) {
        logsById.remove(entry.id)
        entry.job_id?.let { jobId ->
            logsByJob[jobId]?.remove(entry)
            if (logsByJob[jobId].isNullOrEmpty()) {
                logsByJob.remove(jobId)
            }
        }
    }

    private fun filterEntries(jobId: Long?, predicate: (JobLog) -> Boolean): List<JobLog> =
        if (jobId != null) {
            logsByJob[jobId].orEmpty().filter(predicate)
        } else {
            logsById.values.filter(predicate)
        }

    private fun sortedDesc(entries: Collection<JobLog>): List<JobLog> =
        entries.sortedByDescending { it.logtime?.time ?: 0L }

    private fun paginate(entries: List<JobLog>, page: Long?, limit: Long?): List<JobLog> {
        val pageNumber = (page ?: 0).toInt().coerceAtLeast(0)
        val pageSize = (limit ?: 50).toInt().coerceAtLeast(1)
        val from = pageNumber * pageSize
        if (from >= entries.size) {
            return emptyList()
        }
        return entries.subList(from, minOf(from + pageSize, entries.size))
    }

    private fun JobLog.inDateRange(start: Date, end: Date): Boolean {
        val time = logtime ?: return false
        return !time.before(start) && !time.after(end)
    }

    private fun JobLog.matchesLevel(level: String): Boolean =
        this.level?.equals(level, ignoreCase = true) == true

    private fun JobLog.matchesSearch(term: String): Boolean {
        val needle = term.lowercase()
        return message?.lowercase()?.contains(needle) == true ||
            state?.lowercase()?.contains(needle) == true ||
            level?.lowercase()?.contains(needle) == true
    }
}
