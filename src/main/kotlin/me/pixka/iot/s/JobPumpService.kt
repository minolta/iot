package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPump
import me.pixka.iot.r.JobPumpRepository
import me.pixka.iot.r.JobRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class JobPumpService(
    private val repo: JobPumpRepository,
    private val jobRepository: JobRepository,
    private val deviceService: DeviceService,
) {

    fun find(id: Long): JobPump? = repo.findById(id).orElse(null)

    fun findByJobId(jobId: Long): List<JobPump> =
        repo.findByJob_idOrderBySortOrderAscIdAsc(jobId)

    fun findEnabledByJobId(jobId: Long): List<JobPump> =
        repo.findByJob_idAndEnableOrderBySortOrderAscIdAsc(jobId, true)

    fun save(pump: JobPump): JobPump {
        val job = resolveJob(pump) ?: throw IllegalArgumentException("Job not found")
        val device = resolveDevice(pump) ?: throw IllegalArgumentException("Target device not found")
        validatePump(pump)
        pump.job = job
        pump.job_id = job.id
        pump.device = device
        pump.device_id = device.id
        return repo.saveAndFlush(pump)
    }

    @Transactional
    fun replaceForJob(jobId: Long, pumps: List<JobPump>): List<JobPump> {
        if (!jobRepository.existsById(jobId)) {
            throw IllegalArgumentException("Job not found")
        }
        repo.deleteByJob_id(jobId)
        return pumps.mapIndexed { index, incoming ->
            save(
                JobPump(
                    job_id = jobId,
                    device_id = incoming.device_id,
                    device = incoming.device,
                    port = incoming.port,
                    value = incoming.value ?: 1,
                    runtime = incoming.runtime,
                    enable = incoming.enable ?: true,
                    sortOrder = incoming.sortOrder ?: index,
                ),
            )
        }
    }

    fun edit(pump: JobPump): JobPump? {
        val existing = find(pump.id) ?: return null
        val device = resolveDevice(pump)
        if (device != null) {
            existing.device = device
            existing.device_id = device.id
        }
        validatePump(pump)
        existing.port = pump.port
        existing.value = pump.value
        existing.runtime = pump.runtime
        existing.enable = pump.enable
        existing.sortOrder = pump.sortOrder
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

    private fun resolveJob(pump: JobPump): Job? {
        pump.job_id?.let { return jobRepository.findById(it).orElse(null) }
        pump.job?.id?.takeIf { it > 0 }?.let { return jobRepository.findById(it).orElse(null) }
        return null
    }

    private fun resolveDevice(pump: JobPump): Device? {
        pump.device_id?.let { return deviceService.find(it) }
        pump.device?.id?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        pump.device?.mac?.let { return deviceService.findByMac(it) }
        return null
    }

    private fun validatePump(pump: JobPump) {
        val portName = pump.port?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("pump port is required")
        pump.port = portName.lowercase()
    }
}
