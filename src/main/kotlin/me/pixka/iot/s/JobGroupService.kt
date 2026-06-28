package me.pixka.iot.s

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobGroup
import me.pixka.iot.r.JobGroupRepository
import me.pixka.iot.run.JobRunInterface
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service

@Service
class JobGroupService(private val repo: JobGroupRepository) {

    fun save(jobGroup: JobGroup): JobGroup = repo.saveAndFlush(jobGroup)

    fun find(id: Long): JobGroup? = repo.findById(id).orElse(null)

    fun findByName(name: String): JobGroup? = repo.findByName(name)

    fun findOrCreate(name: String): JobGroup {
        val trimmed = name.trim()
        findByName(trimmed)?.let { return it }
        return save(JobGroup(name = trimmed))
    }

    fun all(): List<JobGroup> = repo.findAll()

    fun delete(id: Long): Boolean {
        if (!repo.existsById(id)) {
            return false
        }
        repo.deleteById(id)
        return true
    }

    fun search(search: String, page: Long?, limit: Long?): List<JobGroup> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.search(search, PageRequest.of(pageNumber.toInt(), pageSize.toInt()))
    }

    fun edit(jobGroup: JobGroup): JobGroup? {
        val existing = find(jobGroup.id) ?: return null
        existing.name = jobGroup.name
        return save(existing)
    }
}

internal fun Job.groupIdOrNull(): Long? =
    jobgroup_id?.takeIf { it > 0 } ?: jobgroup?.id?.takeIf { it > 0 }

@Service
class JobGroupRunService {

    fun canRunInGroup(job: Job, runningJobs: Collection<JobRunInterface>): Boolean {
        val groupId = job.groupIdOrNull() ?: return true
        logger.info("Checking canRunInGroup for job id=${job.id} group=$groupId, running count=${runningJobs.size}")
        runningJobs.forEach { worker ->
            if (worker.getJob().groupIdOrNull() == groupId) {
                logger.info("Group $groupId has worker id=${worker.getJobId()} runStatus=${worker.runStatus()} state=${worker.state()}")
            }
        }
        val blocked = runningJobs.any { worker ->
            worker.runStatus() &&
                worker.getJobId() != job.id &&
                worker.getJob().groupIdOrNull() == groupId
        }
        if (blocked) {
            logger.info("Job id=${job.id} waiting - another job in group $groupId is still running")
        }
        return !blocked
    }

    fun isGroupRunning(groupId: Long, runningJobs: Collection<JobRunInterface>, excludeJobId: Long? = null): Boolean =
        runningJobs.any { worker ->
            worker.runStatus() &&
                worker.getJobId() != excludeJobId &&
                worker.getJob().groupIdOrNull() == groupId
        }

    companion object {
        private val logger = LoggerFactory.getLogger(JobGroupRunService::class.java)
    }
}
