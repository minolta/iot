package me.pixka.iot.s

import me.pixka.iot.d.Job
import me.pixka.iot.o.HeapMemoryInfo
import me.pixka.iot.o.RunningTaskDto
import me.pixka.iot.o.RunningTasksResponse
import me.pixka.iot.run.HumidityJobWorker
import me.pixka.iot.run.JobRunInterface
import me.pixka.iot.run.JobWorkerFactory
import me.pixka.iot.run.PortJobWorker
import me.pixka.iot.run.ReadHtJobWorker
import me.pixka.iot.run.ReadVJobWorker
import me.pixka.iot.run.SolarCheckJobWorker
import me.pixka.iot.run.SolarRunJobWorker
import me.pixka.iot.run.TempJobWorker
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import jakarta.annotation.PreDestroy
import java.lang.management.ManagementFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

@Service
class TaskService(
    private val jobService: JobService,
    private val jobPortService: JobPortService,
    private val jobSensorService: JobSensorService,
    private val checkTimeService: CheckTimeService,
    private val jobGroupRunService: JobGroupRunService,
    private val devicePortRunner: DevicePortRunner,
    private val deviceSensorReader: DeviceSensorReader,
    private val jobWorkerFactory: JobWorkerFactory,
) {
    private val runningList = CopyOnWriteArrayList<JobRunInterface>()
    private val futures = ConcurrentHashMap<Long, Future<*>>()
    private val executor: ExecutorService = Executors.newVirtualThreadPerTaskExecutor()

    fun loadJobs(mac: String): List<Job> =
        jobService.findByMac(mac).filter { it.enable != false }

    fun loadJobsByDevice(deviceId: Long): List<Job> =
        jobService.findEnabledByDevice(deviceId)

    fun loadJobsByJobType(jobTypeName: String): List<Job> =
        jobService.findEnabledByJobTypeName(jobTypeName)

    fun run(worker: JobRunInterface): Boolean {
        return try {
            if (checkAlreadyRun(worker)) {
                logger.warn("Job ${worker.getJobId()} is already running")
                false
            } else if (!jobGroupRunService.canRunInGroup(worker.getJob(), runningList)) {
                logger.debug("Job ${worker.getJobId()} waiting - group has another active job")
                false
            } else {
                runningList.add(worker)
                val future = executor.submit(worker)
                futures[worker.getJobId()] = future
                logger.debug("Started job ${worker.getJobId()}, buffer size ${runningList.size}")
                true
            }
        } catch (e: Exception) {
            logger.error("TaskService run failed: ${e.message}")
            false
        }
    }

    fun checkRun(job: Job): Boolean =
        runningList.any { it.getJobId() == job.id && it.runStatus() }

    fun checkAlreadyRun(worker: JobRunInterface): Boolean =
        runningList.any { worker.getJobId() == it.getJobId() && it.runStatus() }

    fun canRun(job: Job): Boolean =
        job.enable != false &&
            checkTimeService.checkTime(job) &&
            !checkRun(job) &&
            jobGroupRunService.canRunInGroup(job, runningList)

    fun loadAndRunByMac(mac: String): Int =
        loadJobs(mac).count { job -> canRun(job) && runJob(job) }

    fun loadAndRunByDevice(deviceId: Long): Int =
        loadJobsByDevice(deviceId).count { job -> canRun(job) && runJob(job) }

    fun loadAndRunByJobType(jobTypeName: String): Int =
        loadJobsByJobType(jobTypeName).count { job -> canRun(job) && runJob(job) }

    fun loadHumidityJobs(): List<Job> =
        HumidityJobWorker.JOB_TYPE_NAMES
            .flatMap { jobService.findEnabledByJobTypeName(it) }
            .distinctBy { it.id }

    fun loadAndRunHumidityJobs(): Int =
        loadHumidityJobs().count { job -> canRun(job) && runJob(job) }

    fun loadReadHtJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(ReadHtJobWorker.JOB_TYPE_NAME)

    fun loadAndRunReadHtJobs(): Int =
        loadReadHtJobs().count { job -> canRun(job) && runJob(job) }

    fun loadReadVJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(ReadVJobWorker.JOB_TYPE_NAME)

    fun loadAndRunReadVJobs(): Int =
        loadReadVJobs().count { job -> canRun(job) && runJob(job) }

    fun loadTempJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(TempJobWorker.JOB_TYPE_NAME)

    fun loadAndRunTempJobs(): Int =
        loadTempJobs().count { job -> canRun(job) && runJob(job) }

    fun loadPortJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(PortJobWorker.JOB_TYPE_NAME)

    fun loadAndRunPortJobs(): Int =
        loadPortJobs().count { job -> canRun(job) && runJob(job) }

    fun loadSolarCheckJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(SolarCheckJobWorker.JOB_TYPE_NAME)

    fun loadAndRunSolarCheckJobs(): Int =
        loadSolarCheckJobs().count { job -> canRun(job) && runJob(job) }

    fun loadSolarJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(SolarRunJobWorker.JOB_TYPE_NAME)

    fun loadAndRunSolarJobs(): Int =
        loadSolarJobs().count { job -> canRun(job) && runJob(job) }

    private fun runJob(job: Job): Boolean {
        val ports = job.ports?.takeIf { it.isNotEmpty() }
            ?: jobPortService.findEnabledByJobId(job.id)
        val sensors = job.sensors?.takeIf { it.isNotEmpty() }
            ?: jobSensorService.findEnabledByJobId(job.id)
        return run(jobWorkerFactory.create(job, ports, sensors))
    }

    fun runningJobs(): List<JobRunInterface> = runningList.toList()

    fun activeCount(): Int = runningList.count { it.runStatus() }

    fun bufferSize(): Int = runningList.size

    fun heapMemoryInfo(): HeapMemoryInfo {
        val heap = ManagementFactory.getMemoryMXBean().heapMemoryUsage
        return HeapMemoryInfo(
            usedBytes = heap.used,
            maxBytes = heap.max,
            committedBytes = heap.committed,
        )
    }

    fun runningTasksResponse(): RunningTasksResponse =
        RunningTasksResponse(
            activeCount = activeCount(),
            bufferSize = bufferSize(),
            heapMemory = heapMemoryInfo(),
            tasks = runningList.map { it.toRunningTaskDto() },
        )

    fun kill(jobId: Long): Boolean {
        val worker = runningList.find { it.getJobId() == jobId } ?: return false
        worker.setRun(false)
        futures.remove(jobId)?.cancel(true)
        logger.info("Kill requested for job $jobId")
        return true
    }

    private fun JobRunInterface.toRunningTaskDto(): RunningTaskDto {
        val job = getJob()
        return RunningTaskDto(
            jobId = getJobId(),
            jobName = job.name,
            description = job.description,
            deviceId = job.device_id ?: job.device?.id,
            deviceName = job.device?.name,
            jobTypeName = job.jobtype?.name,
            running = runStatus(),
            state = state(),
            startedAt = startRun(),
        )
    }

    @Scheduled(fixedDelay = 5_000, initialDelay = 1_000)
    fun removeFinishedJobs(): List<JobRunInterface> {
        val iterator = runningList.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (!item.runStatus()) {
                futures.remove(item.getJobId())
                runningList.remove(item)
            }
        }
        return runningList.toList()
    }

    @PreDestroy
    fun shutdown() {
        executor.close()
    }

    companion object {
        private val logger = LoggerFactory.getLogger(TaskService::class.java)
    }
}
