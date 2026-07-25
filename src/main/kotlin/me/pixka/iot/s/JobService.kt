package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobGroup
import me.pixka.iot.d.JobType
import me.pixka.iot.r.JobRepository
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class JobService(
    private val repo: JobRepository,
    private val deviceService: DeviceService,
    private val jobTypeService: JobTypeService,
    private val jobGroupService: JobGroupService,
    private val jobPortService: JobPortService,
    private val jobPumpService: JobPumpService,
    private val jobSensorService: JobSensorService,
    private val jobLogService: JobLogService,
) {

    fun save(job: Job): Job {
        val device = resolveDevice(job) ?: throw IllegalArgumentException("Device not found")
        val jobType = resolveJobType(job) ?: throw IllegalArgumentException("JobType not found")
        job.device = device
        job.device_id = device.id
        job.jobtype = jobType
        job.jobtype_id = jobType.id
        resolveJobGroup(job)?.let {
            job.jobgroup = it
            job.jobgroup_id = it.id
        }
        val saved = repo.saveAndFlush(job)
        saved.ports = job.ports?.let { jobPortService.replaceForJob(saved.id, it) } ?: emptyList()
        saved.pumps = job.pumps?.let { jobPumpService.replaceForJob(saved.id, it) } ?: emptyList()
        saved.sensors = job.sensors?.let { jobSensorService.replaceForJob(saved.id, it) } ?: emptyList()
        return saved
    }

    fun find(id: Long): Job? = repo.findById(id).orElse(null)?.let { attachDetails(it) }

    fun all(): List<Job> = repo.findAll().map { attachDetails(it) }

    @Transactional
    fun delete(id: Long): Boolean {
        if (!repo.existsById(id)) {
            return false
        }
        jobPortService.deleteByJobId(id)
        jobPumpService.deleteByJobId(id)
        jobSensorService.deleteByJobId(id)
        jobLogService.deleteByJobId(id)
        repo.deleteById(id)
        return true
    }

    fun search(search: String, page: Long?, limit: Long?): List<Job> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.search(search, PageRequest.of(pageNumber.toInt(), pageSize.toInt())).map { attachDetails(it) }
    }

    fun findByDevice(deviceId: Long, page: Long?, limit: Long?): List<Job> {
        val pageNumber = page ?: 0
        val pageSize = limit ?: 50
        return repo.findByDevice_idOrderByPriorityDescIdAsc(deviceId, PageRequest.of(pageNumber.toInt(), pageSize.toInt()))
            .map { attachDetails(it) }
    }

    fun findEnabledByDevice(deviceId: Long): List<Job> =
        repo.findByDevice_idAndEnableOrderByPriorityDescIdAsc(deviceId, true).map { attachDetails(it) }

    fun findEnabledByJobTypeName(jobTypeName: String): List<Job> =
        repo.findByJobtypeNameNormalizedAndEnableOrderByPriorityDescIdAsc(jobTypeName, true).map { attachDetails(it) }

    fun findAllByDevice(deviceId: Long): List<Job> =
        repo.findByDevice_idOrderByPriorityDescIdAsc(deviceId).map { attachDetails(it) }

    fun findByMac(mac: String): List<Job> {
        val device = deviceService.findByMac(mac)
            ?: throw IllegalArgumentException("Device not found")
        return findAllByDevice(device.id)
    }

    fun edit(job: Job): Job? {
        val existing = find(job.id) ?: return null
        val device = resolveDevice(job)
        val jobType = resolveJobType(job)
        if (device != null) {
            existing.device = device
            existing.device_id = device.id
        }
        if (jobType != null) {
            existing.jobtype = jobType
            existing.jobtype_id = jobType.id
        }
        existing.name = job.name
        existing.description = job.description
        existing.enable = job.enable
        existing.enable_logs = job.enable_logs
        existing.max_logs = job.max_logs
        existing.runtime = job.runtime
        existing.waittime = job.waittime
        existing.sdate = job.sdate
        existing.edate = job.edate
        existing.stimes = job.stimes
        existing.etimes = job.etimes
        existing.hlow = job.hlow
        existing.hhigh = job.hhigh
        existing.pump = job.pump
        existing.tlow = job.tlow
        existing.thigh = job.thigh
        existing.vlow = job.vlow
        existing.vhigh = job.vhigh
        existing.priority = job.priority
        resolveJobGroup(job)?.let {
            existing.jobgroup = it
            existing.jobgroup_id = it.id
        } ?: run {
            existing.jobgroup = null
            existing.jobgroup_id = null
        }
        val saved = repo.saveAndFlush(existing)
        saved.ports = job.ports?.let { jobPortService.replaceForJob(saved.id, it) }
            ?: jobPortService.findByJobId(saved.id)
        saved.pumps = job.pumps?.let { jobPumpService.replaceForJob(saved.id, it) }
            ?: jobPumpService.findByJobId(saved.id)
        saved.sensors = job.sensors?.let { jobSensorService.replaceForJob(saved.id, it) }
            ?: jobSensorService.findByJobId(saved.id)
        return saved
    }

    fun attachDetails(job: Job): Job {
        job.ports = jobPortService.findByJobId(job.id)
        job.pumps = jobPumpService.findByJobId(job.id)
        job.sensors = jobSensorService.findByJobId(job.id)
        return job
    }

    private fun resolveDevice(job: Job): Device? {
        job.device_id?.let { return deviceService.find(it) }
        job.device?.id?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        job.device?.mac?.let { return deviceService.findByMac(it) }
        return null
    }

    private fun resolveJobType(job: Job): JobType? {
        job.jobtype_id?.let { return jobTypeService.find(it) }
        job.jobtype?.id?.takeIf { it > 0 }?.let { return jobTypeService.find(it) }
        job.jobtype?.name?.let { return jobTypeService.findByName(it) }
        return null
    }

    private fun resolveJobGroup(job: Job): JobGroup? {
        job.jobgroup_id?.let { return jobGroupService.find(it) }
        job.jobgroup?.id?.takeIf { it > 0 }?.let { return jobGroupService.find(it) }
        job.jobgroup?.name?.trim()?.takeIf { it.isNotEmpty() }?.let { return jobGroupService.findOrCreate(it) }
        return null
    }
}

