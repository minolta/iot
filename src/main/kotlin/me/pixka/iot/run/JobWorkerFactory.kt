package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobSensor
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceSensorReader
import me.pixka.iot.s.DeviceService
import me.pixka.iot.s.JobLogService
import me.pixka.iot.s.SolarService
import org.springframework.stereotype.Component

@Component
class JobWorkerFactory(
    private val checkTimeService: CheckTimeService,
    private val devicePortRunner: DevicePortRunner,
    private val devicePortStatusReader: DevicePortStatusReader,
    private val deviceService: DeviceService,
    private val solarService: SolarService,
    private val deviceSensorReader: DeviceSensorReader,
    private val jobLogService: JobLogService,
) {

    fun create(job: Job, ports: List<JobPort>, sensors: List<JobSensor>): JobRunInterface {
        val jobType = job.jobtype?.name?.trim()?.lowercase()
        val worker = when (jobType) {
            ReadHtJobWorker.JOB_TYPE_NAME ->
                ReadHtJobWorker(job, sensors, checkTimeService, deviceSensorReader)

            ReadVJobWorker.JOB_TYPE_NAME ->
                ReadVJobWorker(job, sensors, checkTimeService, deviceSensorReader)

            TempJobWorker.JOB_TYPE_NAME ->
                TempJobWorker(job, ports, sensors, checkTimeService, devicePortRunner, deviceSensorReader)

            PortJobWorker.JOB_TYPE_NAME ->
                PortJobWorker(job, ports, checkTimeService, devicePortStatusReader, devicePortRunner)

            SolarCheckJobWorker.JOB_TYPE_NAME ->
                SolarCheckJobWorker(job, checkTimeService, solarService, deviceService)

            SolarRunJobWorker.JOB_TYPE_NAME ->
                SolarRunJobWorker(
                    job,
                    ports,
                    sensors,
                    checkTimeService,
                    solarService,
                    deviceService,
                    devicePortStatusReader,
                    devicePortRunner,
                )

            in HumidityJobWorker.JOB_TYPE_NAMES ->
                HumidityJobWorker(job, ports, sensors, checkTimeService, devicePortRunner, deviceSensorReader)

            else ->
                JobWorker(job, ports, sensors, devicePortRunner, deviceSensorReader)
        }
        return if (job.enable_logs == true) {
            LoggingJobWorker(worker, jobLogService)
        } else {
            worker
        }
    }
}
