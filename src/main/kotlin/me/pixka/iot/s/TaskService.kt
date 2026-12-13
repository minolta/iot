package me.pixka.iot.s

import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobPump
import me.pixka.iot.d.JobSensor
import me.pixka.iot.run.LoggingJobWorker
import me.pixka.iot.run.JobDeviceResolver
import me.pixka.iot.run.JobTypeNames
import me.pixka.iot.o.DirectRunResponse
import me.pixka.iot.o.HeapMemoryInfo
import me.pixka.iot.o.RunningTaskDto
import me.pixka.iot.o.RunningTasksResponse
import me.pixka.iot.run.DirectRunJobWorker
import me.pixka.iot.run.HumidityJobWorker
import me.pixka.iot.run.JobRunInterface
import me.pixka.iot.run.JobWorkerFactory
import me.pixka.iot.run.PortJobWorker
import me.pixka.iot.run.ReadHtJobWorker
import me.pixka.iot.run.ReadPressureJobWorker
import me.pixka.iot.run.ReadVJobWorker
import me.pixka.iot.run.SolarCheckJobWorker
import me.pixka.iot.run.SolarMonthlyEnergyJobWorker
import me.pixka.iot.run.SolarRunJobWorker
import me.pixka.iot.run.TempJobWorker
import me.pixka.iot.run.VtaskJobWorker
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import jakarta.annotation.PreDestroy
import java.lang.management.ManagementFactory
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.locks.Condition
import java.util.concurrent.locks.ReentrantLock

@Service
class TaskService(
    private val jobService: JobService,
    private val jobPortService: JobPortService,
    private val jobPumpService: JobPumpService,
    private val jobSensorService: JobSensorService,
    private val deviceService: DeviceService,
    private val checkTimeService: CheckTimeService,
    private val jobGroupRunService: JobGroupRunService,
    private val devicePortRunner: DevicePortRunner,
    private val deviceSensorReader: DeviceSensorReader,
    private val jobWorkerFactory: JobWorkerFactory,
    private val jobLogService: JobLogService,
    private val jobEmailService: JobEmailService,
) {
    private val runningList = CopyOnWriteArrayList<JobRunInterface>()
    private val futures = ConcurrentHashMap<Long, Future<*>>()
    private val queuedAt = ConcurrentHashMap<Long, Date>()
    private val finishedAt = ConcurrentHashMap<Long, Long>()
    private val jobRunMonitors = ConcurrentHashMap<Long, ReentrantLock>()
    private val jobRunConditions = ConcurrentHashMap<Long, Condition>()
    private val executor: ExecutorService = Executors.newVirtualThreadPerTaskExecutor()
    private val waitingInGroup = ConcurrentHashMap.newKeySet<Long>()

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
            } else {
                startWorker(worker)
            }
        } catch (e: Exception) {
            logger.error("TaskService run failed: ${e.message}")
            false
        }
    }

    fun checkRun(job: Job): Boolean =
        isJobRunning(job.id)

    fun checkAlreadyRun(worker: JobRunInterface): Boolean =
        isJobRunning(worker.getJobId())

    fun canRun(job: Job): Boolean =
        job.enable != false &&
            checkTimeService.checkTime(job) &&
            !checkRun(job)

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

    fun loadVtaskJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(VtaskJobWorker.JOB_TYPE_NAME)

    fun loadAndRunVtaskJobs(): Int =
        loadVtaskJobs().count { job -> canRun(job) && runJob(job) }

    fun loadReadPressureJobs(): List<Job> =
        ReadPressureJobWorker.JOB_TYPE_NAMES
            .flatMap { jobService.findEnabledByJobTypeName(it) }
            .distinctBy { it.id }

    fun loadAndRunReadPressureJobs(): Int =
        loadReadPressureJobs().count { job -> canRun(job) && runJob(job) }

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

    fun loadSolarMonthlyEnergyJobs(): List<Job> =
        (jobService.findEnabledByJobTypeName(SolarMonthlyEnergyJobWorker.JOB_TYPE_NAME) +
            jobService.findEnabledByJobTypeName(SolarMonthlyEnergyJobWorker.JOB_TYPE_NAME_ALIAS)).distinctBy { it.id }

    fun loadAndRunSolarMonthlyEnergyJobs(): Int =
        loadSolarMonthlyEnergyJobs().count { job -> canRun(job) && runJob(job) }

    fun directRunJob(jobId: Long): DirectRunResponse {
        if (isJobRunning(jobId)) {
            return DirectRunResponse(jobId, false, "Job is already running")
        }
        waitForJobExit(jobId)

        val freshJob = jobService.find(jobId)
            ?: return DirectRunResponse(jobId, false, "Job not found")

        val ports = (freshJob.ports?.takeIf { it.isNotEmpty() }
            ?: jobPortService.findEnabledByJobId(freshJob.id))
            .also { refreshPortDevices(it) }
        val pumps = (freshJob.pumps?.takeIf { it.isNotEmpty() }
            ?: jobPumpService.findEnabledByJobId(freshJob.id))
            .also { refreshPumpDevices(it) }
        val sensors = (freshJob.sensors?.takeIf { it.isNotEmpty() }
            ?: jobSensorService.findEnabledByJobId(freshJob.id))
            .also { refreshSensorDevices(it) }
        JobDeviceResolver.resolve(deviceService, freshJob.device, freshJob.device_id)?.let { device ->
            freshJob.device = device
            freshJob.device_id = device.id
        }

        val worker = DirectRunJobWorker(
            job = freshJob,
            ports = ports,
            pumps = pumps,
            sensors = sensors,
            portRunner = devicePortRunner,
            sensorReader = deviceSensorReader,
            jobLogService = jobLogService,
        )
        val runnable = if (freshJob.enable_logs == true) {
            LoggingJobWorker(worker, jobLogService)
        } else {
            worker
        }

        return if (runForced(runnable)) {
            DirectRunResponse(jobId, true, "Direct run started")
        } else {
            DirectRunResponse(jobId, false, "Could not start direct run")
        }
    }

    private fun runJob(job: Job): Boolean {
        if (checkRun(job)) {
            return false
        }
        waitForJobExit(job.id)

        val freshJob = jobService.find(job.id) ?: return false
        if (freshJob.enable == false || !checkTimeService.checkTime(freshJob)) {
            return false
        }

        val ports = (freshJob.ports?.takeIf { it.isNotEmpty() }
            ?: jobPortService.findEnabledByJobId(freshJob.id))
            .also { refreshPortDevices(it) }
        val pumps = (freshJob.pumps?.takeIf { it.isNotEmpty() }
            ?: jobPumpService.findEnabledByJobId(freshJob.id))
            .also { refreshPumpDevices(it) }
        val sensors = (freshJob.sensors?.takeIf { it.isNotEmpty() }
            ?: jobSensorService.findEnabledByJobId(freshJob.id))
            .also { refreshSensorDevices(it) }
        JobDeviceResolver.resolve(deviceService, freshJob.device, freshJob.device_id)?.let { device ->
            freshJob.device = device
            freshJob.device_id = device.id
        }
        return run(jobWorkerFactory.create(freshJob, ports, pumps, sensors))
    }

    private fun runForced(worker: JobRunInterface): Boolean {
        return try {
            if (checkAlreadyRun(worker)) {
                logger.warn("Job ${worker.getJobId()} is already running")
                false
            } else {
                startWorker(worker, directRun = true)
            }
        } catch (e: Exception) {
            logger.error("TaskService direct run failed: ${e.message}")
            false
        }
    }

    private fun startWorker(worker: JobRunInterface, directRun: Boolean = false): Boolean {
        pruneFinishedWorkers(worker.getJobId())
        val jobId = worker.getJobId()
        worker.setRun(true)
        queuedAt[jobId] = Date()
        finishedAt.remove(jobId)
        runningList.add(worker)
        val lock = jobRunLock(jobId)
        val future = executor.submit {
            var executionError: Exception? = null
            try {
                waitForGroupExit(worker.getJob())
                worker.run()
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                logger.warn("Job $jobId interrupted: ${e.message}")
                executionError = e
            } catch (e: Exception) {
                logger.error("Job $jobId worker failed: ${e.message}", e)
                executionError = e
            } finally {
                val finalState = worker.state()
                val freshJob = jobService.find(jobId) ?: worker.getJob()
                val isError = executionError != null ||
                    finalState?.contains("error", ignoreCase = true) == true ||
                    finalState?.startsWith("interrupted", ignoreCase = true) == true

                if (isError) {
                    val errMsg = executionError?.message ?: finalState ?: "Job encountered an error"
                    jobEmailService.sendNotificationIfNeeded(freshJob, "ERROR", errMsg)
                } else {
                    jobEmailService.sendNotificationIfNeeded(freshJob, "COMPLETE", finalState ?: "Job completed successfully")
                }

                worker.setRun(false)
                markWorkerFinished(jobId)
                runningList.remove(worker)
                futures.remove(jobId)
                finishedAt.remove(jobId)
                queuedAt.remove(jobId)
                lock.lock()
                try {
                    jobRunCondition(jobId).signalAll()
                } finally {
                    lock.unlock()
                }
            }
        }
        futures[jobId] = future
        if (directRun) {
            logger.info("Direct run started job $jobId")
        } else {
            logger.debug("Started job $jobId, buffer size ${runningList.size}")
        }
        return true
    }

    private fun markWorkerFinished(jobId: Long) {
        finishedAt[jobId] = System.currentTimeMillis()
        queuedAt.remove(jobId)
    }

    private fun isJobRunning(jobId: Long): Boolean {
        clearStaleRunningFlags()
        return runningList.any { it.getJobId() == jobId && it.runStatus() }
    }

    /** Clears run flags left set after the worker thread has already finished (e.g. after an error). */
    private fun clearStaleRunningFlags() {
        runningList.forEach { worker ->
            val jobId = worker.getJobId()
            if (!worker.runStatus()) return@forEach
            val future = futures[jobId]
            if (future != null && future.isDone) {
                logger.warn("Clearing stale running flag for job $jobId")
                worker.setRun(false)
                markWorkerFinished(jobId)
                signalJobRunExit(jobId)
            }
        }
    }

    private fun jobRunLock(jobId: Long): ReentrantLock =
        jobRunMonitors.computeIfAbsent(jobId) { ReentrantLock() }

    private fun jobRunCondition(jobId: Long): Condition =
        jobRunConditions.computeIfAbsent(jobId) { jobRunLock(jobId).newCondition() }

    private fun waitForJobExit(jobId: Long) {
        val lock = jobRunLock(jobId)
        val condition = jobRunCondition(jobId)
        lock.lock()
        try {
            while (isJobRunning(jobId)) {
                logger.info("Job $jobId waiting for previous run to exit")
                try {
                    condition.await()
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
            }
        } finally {
            lock.unlock()
        }
    }

    private fun signalJobRunExit(jobId: Long) {
        val lock = jobRunLock(jobId)
        lock.lock()
        try {
            jobRunCondition(jobId).signalAll()
        } finally {
            lock.unlock()
        }
    }

    private fun refreshPortDevices(ports: List<JobPort>) {
        ports.forEach { port ->
            JobDeviceResolver.resolve(deviceService, port.device, port.device_id)?.let { device ->
                port.device = device
                port.device_id = device.id
            }
        }
    }

    private fun refreshPumpDevices(pumps: List<JobPump>) {
        pumps.forEach { pump ->
            JobDeviceResolver.resolve(deviceService, pump.device, pump.device_id)?.let { device ->
                pump.device = device
                pump.device_id = device.id
            }
        }
    }

    private fun refreshSensorDevices(sensors: List<JobSensor>) {
        sensors.forEach { sensor ->
            JobDeviceResolver.resolve(deviceService, sensor.device, sensor.device_id)?.let { device ->
                sensor.device = device
                sensor.device_id = device.id
            }
        }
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

    fun runningTasksResponse(jobTypeName: String? = null): RunningTasksResponse {
        val normalizedFilter = jobTypeName?.trim()?.takeIf { it.isNotEmpty() }
        val tasks = runningList
            .map { it.toRunningTaskDto() }
            .filter { task ->
                normalizedFilter == null ||
                    JobTypeNames.matchesTaskFilter(task.jobTypeName, normalizedFilter)
            }
            .sortedWith(compareByDescending<RunningTaskDto> { it.running }.thenByDescending { it.startedAt })
        return RunningTasksResponse(
            activeCount = runningList.count { it.runStatus() },
            bufferSize = runningList.size,
            heapMemory = heapMemoryInfo(),
            tasks = tasks,
        )
    }

    fun kill(jobId: Long): Boolean {
        val worker = runningList.find { it.getJobId() == jobId } ?: return false
        worker.setRun(false)
        futures.remove(jobId)?.cancel(true)
        markWorkerFinished(jobId)
        signalJobRunExit(jobId)
        logger.info("Kill requested for job $jobId")
        return true
    }

    private fun JobRunInterface.toRunningTaskDto(): RunningTaskDto {
        val job = getJob()
        val fresh = jobService.find(job.id)
        val resolvedJob = fresh ?: job
        val device = JobDeviceResolver.resolve(deviceService, resolvedJob.device, resolvedJob.device_id)
            ?: resolvedJob.device
        val isWaitingQueue = waitingInGroup.contains(resolvedJob.id)
        return RunningTaskDto(
            jobId = getJobId(),
            jobName = resolvedJob.name,
            description = resolvedJob.description,
            deviceId = device?.id ?: resolvedJob.device_id,
            deviceName = device?.name,
            jobTypeName = resolvedJob.jobtype?.name ?: job.jobtype?.name,
            running = runStatus(),
            state = if (isWaitingQueue) "Queue" else state(),
            startedAt = startRun() ?: queuedAt[getJobId()],
        )
    }

    @Scheduled(fixedDelayString = "\${iot.runner.clean-fixed-delay-ms:5000}", initialDelay = 1_000)
    fun removeFinishedJobs(): List<JobRunInterface> {
        clearStaleRunningFlags()
        val now = System.currentTimeMillis()
        val removedJobIds = mutableSetOf<Long>()
        runningList.removeIf { worker ->
            val jobId = worker.getJobId()
            if (worker.runStatus()) {
                return@removeIf false
            }
            val future = futures[jobId]
            if (future != null && !future.isDone) {
                return@removeIf false
            }
            val finished = finishedAt[jobId]
            if (finished == null) {
                return@removeIf false
            }
            if (now - finished >= FINISHED_RETENTION_MS) {
                futures.remove(jobId)
                finishedAt.remove(jobId)
                queuedAt.remove(jobId)
                removedJobIds.add(jobId)
                true
            } else {
                false
            }
        }
        removedJobIds.forEach { signalJobRunExit(it) }
        return runningList.toList()
    }

    private fun pruneFinishedWorkers(jobId: Long) {
        if (runningList.removeIf { it.getJobId() == jobId && !it.runStatus() }) {
            signalJobRunExit(jobId)
        }
    }

    @PreDestroy
    fun shutdown() {
        executor.close()
    }

    private fun isGroupActivelyRunning(groupId: Long, excludeJobId: Long): Boolean {
        return runningList.any { worker ->
            worker.getJobId() != excludeJobId &&
                worker.getJob().groupIdOrNull() == groupId &&
                worker.runStatus() &&
                !waitingInGroup.contains(worker.getJobId())
        }
    }

    private fun waitForGroupExit(job: Job) {
        val groupId = job.groupIdOrNull() ?: return
        waitingInGroup.add(job.id)
        try {
            while (true) {
                if (!isGroupActivelyRunning(groupId, job.id)) {
                    val firstWaiting = runningList.firstOrNull { worker ->
                        worker.getJob().groupIdOrNull() == groupId &&
                            waitingInGroup.contains(worker.getJobId())
                    }
                    if (firstWaiting == null || firstWaiting.getJobId() == job.id) {
                        break
                    }
                }
                try {
                    java.util.concurrent.TimeUnit.MILLISECONDS.sleep(200)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
            }
        } finally {
            waitingInGroup.remove(job.id)
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(TaskService::class.java)
        private const val FINISHED_RETENTION_MS = 120_000L
    }
}
