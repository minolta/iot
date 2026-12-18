package me.pixka.iot.run

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobPump
import me.pixka.iot.d.JobSensor
import me.pixka.iot.s.CheckTimeService
import me.pixka.iot.s.DevicePollingService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DevicePortStatusReader
import me.pixka.iot.s.DeviceSensorReader
import me.pixka.iot.s.DeviceService
import me.pixka.iot.s.JobLogService
import me.pixka.iot.s.SolarService
import me.pixka.iot.s.DeviceSolarReader
import me.pixka.iot.s.HumidityCacheService
import me.pixka.iot.s.SolarMonthlyEnergyService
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
    private val deviceSolarReader: DeviceSolarReader,
    private val solarMonthlyEnergyService: SolarMonthlyEnergyService,
    private val devicePollingService: DevicePollingService,
    private val humidityCacheService: HumidityCacheService
) {

    fun create(job: Job, ports: List<JobPort>, pumps: List<JobPump>, sensors: List<JobSensor>): JobRunInterface {
        val jobType = JobTypeNames.normalize(job.jobtype?.name)
        val worker = when {
            JobTypeNames.matches(jobType, ReadHtJobWorker.JOB_TYPE_NAME) ->
                ReadHtJobWorker(job, sensors, checkTimeService, deviceSensorReader, deviceService, devicePortStatusReader)

            JobTypeNames.matches(jobType, ReadVJobWorker.JOB_TYPE_NAME) ->
                ReadVJobWorker(job, sensors, checkTimeService, deviceSensorReader, deviceService, devicePortStatusReader)

            ReadPressureJobWorker.JOB_TYPE_NAMES.any { JobTypeNames.matches(job.jobtype?.name, it) } ->
                ReadPressureJobWorker(job, sensors, checkTimeService, deviceSensorReader, deviceService, devicePortStatusReader)

            JobTypeNames.matches(jobType, TempJobWorker.JOB_TYPE_NAME) ->
                TempJobWorker(
                    job,
                    ports,
                    sensors,
                    checkTimeService,
                    jobLogService,
                    deviceService,
                    devicePortRunner,
                    deviceSensorReader,
                    devicePortStatusReader,
                )

            JobTypeNames.matches(jobType, PortJobWorker.JOB_TYPE_NAME, "port") ->
                PortJobWorker(job, ports, checkTimeService, deviceService, devicePortStatusReader, jobLogService,
                    devicePortRunner,sensors,devicePollingService)

            JobTypeNames.matches(jobType, SolarCheckJobWorker.JOB_TYPE_NAME, SolarCheckJobWorker.JOB_TYPE_NAME_2) ->
                SolarCheckJobWorker(job, sensors, checkTimeService, solarService, deviceService)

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

            JobTypeNames.matches(
                jobType,
                SolarMonthlyEnergyJobWorker.JOB_TYPE_NAME,
                SolarMonthlyEnergyJobWorker.JOB_TYPE_NAME_ALIAS
            ) ->
                SolarMonthlyEnergyJobWorker(
                    job,
                    sensors,
                    checkTimeService,
                    deviceSolarReader,
                    deviceService,
                    solarMonthlyEnergyService,
                )

            HumidityJobWorker.JOB_TYPE_NAMES.any { JobTypeNames.matches(job.jobtype?.name, it) } ->
                HumidityJobWorker(
                    job,
                    ports,
                    pumps,
                    sensors,
                    checkTimeService,
                    deviceService,
                    jobLogService,
                    devicePortRunner,
                    deviceSensorReader,
                    devicePortStatusReader,
                    humidityCacheService
                )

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
                    devicePortStatusReader,
                )

            else ->
                JobWorker(job, ports, sensors, devicePortRunner, deviceSensorReader, deviceService, devicePortStatusReader)
        }
        return if (job.enable_logs == true) {
            LoggingJobWorker(worker, jobLogService)
        } else {
            worker
        }
    }
}
