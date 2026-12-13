package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobGroup
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobPump
import me.pixka.iot.d.JobSensor
import me.pixka.iot.d.JobType
import me.pixka.iot.o.JobImportDeviceRef
import me.pixka.iot.o.JobImportJobGroupRef
import me.pixka.iot.o.JobImportJobTypeRef
import me.pixka.iot.o.JobImportPortRecord
import me.pixka.iot.o.JobImportPumpRecord
import me.pixka.iot.o.JobImportRecord
import me.pixka.iot.o.JobImportResult
import me.pixka.iot.o.JobImportSensorRecord
import me.pixka.iot.r.JobRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Date

@Service
class JobImportService(
    private val jobService: JobService,
    private val jobRepository: JobRepository,
    private val deviceService: DeviceService,
    private val jobTypeService: JobTypeService,
    private val jobGroupService: JobGroupService,
) {

    fun export(deviceId: Long? = null): List<JobImportRecord> {
        val jobs = if (deviceId != null) {
            jobService.findAllByDevice(deviceId)
        } else {
            jobService.all()
        }
        return jobs.map { toExportRecord(it) }
    }

    @Transactional
    fun import(records: List<JobImportRecord>, updateExisting: Boolean = true): JobImportResult {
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

                val device = resolveDevice(record.device, record.device_id)
                    ?: run {
                        skipped++
                        errors.add("$label: device not found")
                        return@forEachIndexed
                    }

                val jobType = resolveJobType(record.jobtype, record.jobtype_id)
                    ?: run {
                        skipped++
                        errors.add("$label: job type is required")
                        return@forEachIndexed
                    }

                val job = toJob(record, name, device, jobType)
                resolveJobGroup(record.jobgroup, record.jobgroup_id)?.let {
                    job.jobgroup = it
                    job.jobgroup_id = it.id
                }

                val existing = jobRepository.findByDevice_idAndNameIgnoreCase(device.id, name)
                if (existing == null) {
                    saved.add(jobService.save(job))
                    created++
                } else if (updateExisting) {
                    job.id = existing.id
                    saved.add(
                        jobService.edit(job)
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

    private fun toExportRecord(job: Job): JobImportRecord =
        JobImportRecord().apply {
            name = job.name
            description = job.description
            device = job.device?.let { device ->
                JobImportDeviceRef(
                    mac = device.mac,
                    name = device.name,
                )
            }
            jobtype = job.jobtype?.let { type ->
                JobImportJobTypeRef(
                    name = type.name,
                    description = type.description,
                )
            }
            jobgroup = job.jobgroup?.let { group ->
                JobImportJobGroupRef(name = group.name)
            }
            enable = job.enable
            enable_logs = job.enable_logs
            max_logs = job.max_logs
            runtime = job.runtime
            waittime = job.waittime
            sdate = job.sdate?.time
            edate = job.edate?.time
            stimes = job.stimes
            etimes = job.etimes
            hlow = job.hlow
            hhigh = job.hhigh
            pump = job.pump
            tlow = job.tlow
            thigh = job.thigh
            vlow = job.vlow
            vhigh = job.vhigh
            priority = job.priority
            ports = job.ports?.map { port ->
                JobImportPortRecord().apply {
                    device = port.device?.let { device ->
                        JobImportDeviceRef(mac = device.mac, name = device.name)
                    }
                    this.port = port.port
                    logic = port.logic
                    value = port.value
                    runtime = port.runtime
                    waittime = port.waittime
                    startDelay = port.startDelay
                    enable = port.enable
                    sortOrder = port.sortOrder
                }
            }
            pumps = job.pumps?.map { pump ->
                JobImportPumpRecord().apply {
                    device = pump.device?.let { device ->
                        JobImportDeviceRef(mac = device.mac, name = device.name)
                    }
                    port = pump.port
                    value = pump.value
                    runtime = pump.runtime
                    enable = pump.enable
                    sortOrder = pump.sortOrder
                }
            }
            sensors = job.sensors?.map { sensor ->
                JobImportSensorRecord().apply {
                    device = sensor.device?.let { device ->
                        JobImportDeviceRef(mac = device.mac, name = device.name)
                    }
                    name = sensor.name
                    sensorType = sensor.sensorType
                    readPath = sensor.readPath
                    enable = sensor.enable
                    sortOrder = sensor.sortOrder
                }
            }
        }

    private fun toJob(
        record: JobImportRecord,
        name: String,
        device: Device,
        jobType: JobType,
    ): Job = Job(
        name = name,
        description = record.description,
        device = device,
        device_id = device.id,
        jobtype = jobType,
        jobtype_id = jobType.id,
        enable = record.enable,
        enable_logs = record.enable_logs,
        max_logs = record.max_logs,
        runtime = record.runtime,
        waittime = record.waittime,
        sdate = toDate(record.sdate),
        edate = toDate(record.edate),
        stimes = record.stimes,
        etimes = record.etimes,
        hlow = record.hlow,
        hhigh = record.hhigh,
        pump = record.pump,
        tlow = record.tlow,
        thigh = record.thigh,
        vlow = record.vlow,
        vhigh = record.vhigh,
        priority = record.priority,
        ports = record.ports?.map { toJobPort(it, device) },
        pumps = record.pumps?.map { toJobPump(it, device) },
        sensors = record.sensors?.map { toJobSensor(it, device) },
    )

    private fun toJobPump(record: JobImportPumpRecord, defaultDevice: Device): JobPump =
        JobPump(
            device = resolveDevice(record.device, record.device_id) ?: defaultDevice,
            port = record.port,
            value = record.value ?: 1,
            runtime = record.runtime,
            enable = record.enable,
            sortOrder = record.sortOrder,
        )

    private fun toJobPort(record: JobImportPortRecord, defaultDevice: Device): JobPort =
        JobPort(
            device = resolveDevice(record.device, record.device_id) ?: defaultDevice,
            port = record.port,
            logic = record.logic,
            value = record.value,
            runtime = record.runtime,
            waittime = record.waittime,
            startDelay = record.startDelay,
            enable = record.enable,
            sortOrder = record.sortOrder,
        )

    private fun toJobSensor(record: JobImportSensorRecord, defaultDevice: Device): JobSensor =
        JobSensor(
            device = resolveDevice(record.device, record.device_id) ?: defaultDevice,
            name = record.name,
            sensorType = record.sensorType,
            readPath = record.readPath,
            enable = record.enable,
            sortOrder = record.sortOrder,
        )

    private fun resolveDevice(ref: JobImportDeviceRef?, deviceId: Long? = null): Device? {
        val targetId = ref?.id ?: deviceId
        if (targetId != null) {
            val existing = deviceService.find(targetId)
            if (existing != null) return existing
        }
        val mac = ref?.mac?.trim()?.takeIf { it.isNotEmpty() }
        if (mac != null) {
            val existing = deviceService.findByMac(mac) ?: deviceService.findByMacIgnoreCase(mac)
            if (existing != null) return existing
            return deviceService.save(
                Device(
                    name = ref?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Device $mac",
                    mac = mac,
                    code = mac,
                )
            )
        }
        if (targetId != null) {
            return deviceService.save(
                Device(
                    name = ref?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Device $targetId",
                    mac = "DEV_$targetId",
                    code = "DEV_$targetId",
                )
            )
        }
        return null
    }

    private fun resolveJobType(ref: JobImportJobTypeRef?, jobTypeId: Long? = null): JobType? {
        val targetId = ref?.id ?: jobTypeId
        if (targetId != null) {
            val existing = jobTypeService.find(targetId)
            if (existing != null) return existing
        }
        val name = ref?.name?.trim()?.takeIf { it.isNotEmpty() }
        if (name != null) {
            return jobTypeService.ensureJobType(name, ref?.description)
        }
        if (targetId != null) {
            return jobTypeService.ensureJobType("JobType $targetId", ref?.description)
        }
        return null
    }

    private fun resolveJobGroup(ref: JobImportJobGroupRef?, jobGroupId: Long? = null): JobGroup? {
        val targetId = ref?.id ?: jobGroupId
        if (targetId != null) {
            val existing = jobGroupService.find(targetId)
            if (existing != null) return existing
        }
        val name = ref?.name?.trim()?.takeIf { it.isNotEmpty() }
        if (name != null) {
            return jobGroupService.findOrCreate(name)
        }
        if (targetId != null) {
            return jobGroupService.findOrCreate("JobGroup $targetId")
        }
        return null
    }

    private fun toDate(epochMillis: Long?): Date? =
        epochMillis?.takeIf { it > 0 }?.let { Date(it) }
}
