package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobPump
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

    fun create(job: Job, ports: List<JobPort>, pumps: List<JobPump>, sensors: List<JobSensor>): JobRunInterface {
        val jobType = JobTypeNames.normalize(job.jobtype?.name)
        val worker = when {
            JobTypeNames.matches(jobType, ReadHtJobWorker.JOB_TYPE_NAME) ->
                ReadHtJobWorker(job, sensors, checkTimeService, deviceSensorReader)

            JobTypeNames.matches(jobType, ReadVJobWorker.JOB_TYPE_NAME) ->
                ReadVJobWorker(job, sensors, checkTimeService, deviceSensorReader)

            ReadPressureJobWorker.JOB_TYPE_NAMES.any { JobTypeNames.matches(job.jobtype?.name, it) } ->
                ReadPressureJobWorker(job, sensors, checkTimeService, deviceSensorReader)

            JobTypeNames.matches(jobType, TempJobWorker.JOB_TYPE_NAME) ->
                TempJobWorker(job, ports, sensors, checkTimeService, jobLogService, deviceService, devicePortRunner, deviceSensorReader)

            JobTypeNames.matches(jobType, PortJobWorker.JOB_TYPE_NAME, "port") ->
                PortJobWorker(job, ports, checkTimeService, deviceService, devicePortStatusReader, jobLogService, devicePortRunner)

            JobTypeNames.matches(jobType, SolarCheckJobWorker.JOB_TYPE_NAME) ->
                SolarCheckJobWorker(job, checkTimeService, solarService, deviceService)

            JobTypeNames.matches(jobType, SolarRunJobWorker.JOB_TYPE_NAME) ->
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

            HumidityJobWorker.JOB_TYPE_NAMES.any { JobTypeNames.matches(job.jobtype?.name, it) } ->
                HumidityJobWorker(job, ports, pumps, sensors, checkTimeService, deviceService, jobLogService, devicePortRunner, deviceSensorReader)

            JobTypeNames.matches(jobType, VtaskJobWorker.JOB_TYPE_NAME) ->
                VtaskJobWorker(
                    job,
                    ports,
                    sensors,
                    checkTimeService,
                    jobLogService,
                    deviceService,
                    devicePortRunner,
                    deviceSensorReader,
                )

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
