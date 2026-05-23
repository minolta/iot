package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Humidity
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobSensor
import me.pixka.iot.d.VoltBatter
import me.pixka.iot.r.JobRepository
import me.pixka.iot.r.JobSensorRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class JobSensorService(
    private val repo: JobSensorRepository,
    private val jobRepository: JobRepository,
    private val deviceService: DeviceService,
) {

    fun find(id: Long): JobSensor? = repo.findById(id).orElse(null)

    fun findByJobId(jobId: Long): List<JobSensor> =
        repo.findByJob_idOrderBySortOrderAscIdAsc(jobId)

    fun findEnabledByJobId(jobId: Long): List<JobSensor> =
        repo.findByJob_idAndEnableOrderBySortOrderAscIdAsc(jobId, true)

    fun findByJobDeviceMac(mac: String): List<JobSensor> {
        val device = deviceService.findByMac(mac)
            ?: throw IllegalArgumentException("Device not found")
        return repo.findByJobDeviceId(device.id)
    }

    fun save(sensor: JobSensor): JobSensor {
        val job = resolveJob(sensor) ?: throw IllegalArgumentException("Job not found")
        val device = resolveDevice(sensor) ?: throw IllegalArgumentException("Sensor device not found")
        validateSensor(sensor)
        sensor.job = job
        sensor.job_id = job.id
        sensor.device = device
        sensor.device_id = device.id
        return repo.saveAndFlush(sensor)
    }

    @Transactional
    fun replaceForJob(jobId: Long, sensors: List<JobSensor>): List<JobSensor> {
        if (!jobRepository.existsById(jobId)) {
            throw IllegalArgumentException("Job not found")
        }
        repo.deleteByJob_id(jobId)
        return sensors.mapIndexed { index, incoming ->
            save(
                JobSensor(
                    job_id = jobId,
                    device_id = incoming.device_id,
                    device = incoming.device,
                    name = incoming.name,
                    sensorType = incoming.sensorType ?: "humidity",
                    readPath = incoming.readPath ?: "/",
                    enable = incoming.enable ?: true,
                    sortOrder = incoming.sortOrder ?: index,
                ),
            )
        }
    }

    fun edit(sensor: JobSensor): JobSensor? {
        val existing = find(sensor.id) ?: return null
        val device = resolveDevice(sensor)
        if (device != null) {
            existing.device = device
            existing.device_id = device.id
        }
        validateSensor(sensor)
        existing.name = sensor.name
        existing.sensorType = sensor.sensorType
        existing.readPath = sensor.readPath
        existing.enable = sensor.enable
        existing.sortOrder = sensor.sortOrder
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

    private fun resolveJob(sensor: JobSensor): Job? {
        sensor.job_id?.let { return jobRepository.findById(it).orElse(null) }
        sensor.job?.id?.takeIf { it > 0 }?.let { return jobRepository.findById(it).orElse(null) }
        return null
    }

    private fun resolveDevice(sensor: JobSensor): Device? {
        sensor.device_id?.let { return deviceService.find(it) }
        sensor.device?.id?.takeIf { it > 0 }?.let { return deviceService.find(it) }
        sensor.device?.mac?.let { return deviceService.findByMac(it) }
        return null
    }

    private fun validateSensor(sensor: JobSensor) {
        sensor.sensorType = sensor.sensorType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "humidity"
        val path = sensor.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: "/"
        sensor.readPath = if (path.startsWith("/")) path else "/$path"
    }
}
