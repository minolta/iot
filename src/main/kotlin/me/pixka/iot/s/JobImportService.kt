package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobGroup
import me.pixka.iot.d.JobType
import me.pixka.iot.o.JobImportResult
import me.pixka.iot.r.JobRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class JobImportService(
    private val jobService: JobService,
    private val jobRepository: JobRepository,
    private val deviceService: DeviceService,
    private val jobTypeService: JobTypeService,
    private val jobGroupService: JobGroupService,
) {

    @Transactional
    fun import(records: List<Job>, updateExisting: Boolean = true): JobImportResult {
        var created = 0
        var updated = 0
        var skipped = 0
        val errors = mutableListOf<String>()
        val saved = mutableListOf<Job>()

        records.forEachIndexed { index, record ->
            val label = record.name?.trim()?.takeIf { it.isNotEmpty() } ?: "record #${index + 1}"
            try {
                val name = record.name?.trim()?.takeIf { it.isNotEmpty() }
                    ?: run {
                        skipped++
                        errors.add("$label: name is required")
                        return@forEachIndexed
                    }

                val device = resolveDevice(record)
                    ?: run {
                        skipped++
                        errors.add("$label: device not found")
                        return@forEachIndexed
                    }

                val jobType = resolveJobType(record)
                    ?: run {
                        skipped++
                        errors.add("$label: job type not found")
                        return@forEachIndexed
                    }

                record.name = name
                record.device = device
                record.device_id = device.id
                record.jobtype = jobType
                record.jobtype_id = jobType.id
                resolveJobGroup(record)?.let {
                    record.jobgroup = it
                    record.jobgroup_id = it.id
                }

                val existing = jobRepository.findByDevice_idAndNameIgnoreCase(device.id, name)
                if (existing == null) {
                    saved.add(jobService.save(record))
                    created++
                } else if (updateExisting) {
                    record.id = existing.id
                    saved.add(
                        jobService.edit(record)
                            ?: throw IllegalStateException("Could not update existing job"),
                    )
                    updated++
                } else {
                    skipped++
                }
            } catch (e: Exception) {
                skipped++
                errors.add("$label: ${e.message}")
            }
        }

        return JobImportResult(
            created = created,
            updated = updated,
            skipped = skipped,
            total = records.size,
            errors = errors,
            jobs = saved,
        )
    }

    private fun resolveDevice(record: Job): Device? {
        record.device_id?.let { return deviceService.find(it) }
        record.device?.id?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        record.device?.mac?.trim()?.takeIf { it.isNotEmpty() }?.let { return deviceService.findByMac(it) }
        return null
    }

    private fun resolveJobType(record: Job): JobType? {
        record.jobtype_id?.let { return jobTypeService.find(it) }
        record.jobtype?.id?.takeIf { it > 0 }?.let { return jobTypeService.find(it) }
        record.jobtype?.name?.trim()?.takeIf { it.isNotEmpty() }?.let { return jobTypeService.findByName(it) }
        return null
    }

    private fun resolveJobGroup(record: Job): JobGroup? {
        record.jobgroup_id?.let { return jobGroupService.find(it) }
        record.jobgroup?.id?.takeIf { it > 0 }?.let { return jobGroupService.find(it) }
        record.jobgroup?.name?.trim()?.takeIf { it.isNotEmpty() }?.let { return jobGroupService.findOrCreate(it) }
        return null
    }
}
