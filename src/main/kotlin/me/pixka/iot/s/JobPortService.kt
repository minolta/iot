package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.r.JobPortRepository
import me.pixka.iot.r.JobRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class JobPortService(
    private val repo: JobPortRepository,
    private val jobRepository: JobRepository,
    private val deviceService: DeviceService,
) {

    fun find(id: Long): JobPort? = repo.findById(id).orElse(null)

    fun findByJobId(jobId: Long): List<JobPort> =
        repo.findByJob_idOrderBySortOrderAscIdAsc(jobId)

    fun findEnabledByJobId(jobId: Long): List<JobPort> =
        repo.findByJob_idAndEnableOrderBySortOrderAscIdAsc(jobId, true)

    fun save(port: JobPort): JobPort {
        val job = resolveJob(port) ?: throw IllegalArgumentException("Job not found")
        val device = resolveDevice(port) ?: throw IllegalArgumentException("Target device not found")
        validatePort(port)
        port.job = job
        port.job_id = job.id
        port.device = device
        port.device_id = device.id
        return repo.saveAndFlush(port)
    }

    @Transactional
    fun replaceForJob(jobId: Long, ports: List<JobPort>): List<JobPort> {
        if (!jobRepository.existsById(jobId)) {
            throw IllegalArgumentException("Job not found")
        }
        repo.deleteByJob_id(jobId)
        return ports.mapIndexed { index, incoming ->
            save(
                JobPort(
                    job_id = jobId,
                    device_id = incoming.device_id,
                    device = incoming.device,
                    port = incoming.port,
                    logic = incoming.logic,
                    value = incoming.value,
                    runtime = incoming.runtime,
                    waittime = incoming.waittime,
                    startDelay = incoming.startDelay,
                    enable = incoming.enable ?: true,
                    sortOrder = incoming.sortOrder ?: index,
                ),
            )
        }
    }

    fun edit(port: JobPort): JobPort? {
        val existing = find(port.id) ?: return null
        val device = resolveDevice(port)
        if (device != null) {
            existing.device = device
            existing.device_id = device.id
        }
        validatePort(port)
        existing.port = port.port
        existing.logic = port.logic
        existing.value = port.value
        existing.runtime = port.runtime
        existing.waittime = port.waittime
        existing.startDelay = port.startDelay
        existing.enable = port.enable
        existing.sortOrder = port.sortOrder
        return repo.saveAndFlush(existing)
    }

    fun delete(id: Long): Boolean {
        if (!repo.existsById(id)) {
            return false
        }
        repo.deleteById(id)
        return true
    }

    fun deleteByJobId(jobId: Long) {
        repo.deleteByJob_id(jobId)
    }

    private fun resolveJob(port: JobPort): Job? {
        port.job_id?.let { return jobRepository.findById(it).orElse(null) }
        port.job?.id?.takeIf { it > 0 }?.let { return jobRepository.findById(it).orElse(null) }
        return null
    }

    private fun resolveDevice(port: JobPort): Device? {
        port.device_id?.let { return deviceService.find(it) }
        port.device?.id?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        port.device?.mac?.let { return deviceService.findByMac(it) }
        return null
    }

    private fun validatePort(port: JobPort) {
        val portName = port.port?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("port is required")
        port.port = portName.uppercase()
        if (port.logic.isNullOrBlank() && port.value == null) {
            throw IllegalArgumentException("logic or value is required")
        }
    }
}
