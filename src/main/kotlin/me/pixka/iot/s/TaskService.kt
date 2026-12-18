package me.pixka.iot.s

import jakarta.annotation.PreDestroy
import java.lang.management.ManagementFactory
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.Condition
import java.util.concurrent.locks.ReentrantLock
import me.pixka.iot.d.Job
import me.pixka.iot.d.JobPort
import me.pixka.iot.d.JobPump
import me.pixka.iot.d.JobSensor
import me.pixka.iot.o.DirectRunResponse
import me.pixka.iot.o.HeapMemoryInfo
import me.pixka.iot.o.RunningTaskDto
import me.pixka.iot.o.RunningTasksResponse
import me.pixka.iot.run.DirectRunJobWorker
import me.pixka.iot.run.HumidityJobWorker
import me.pixka.iot.run.JobDeviceResolver
import me.pixka.iot.run.JobRunInterface
import me.pixka.iot.run.JobTypeNames
import me.pixka.iot.run.JobWorkerFactory
import me.pixka.iot.run.LoggingJobWorker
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
    private val groupLocks = ConcurrentHashMap<Long, ReentrantLock>()
    private val groupConditions = ConcurrentHashMap<Long, Condition>()
    private val groupQueues = ConcurrentHashMap<Long, ConcurrentLinkedQueue<Long>>()
    private val executor: ExecutorService = Executors.newVirtualThreadPerTaskExecutor()
    private val waitingInGroup = ConcurrentHashMap.newKeySet<Long>()
    private val runSeq = AtomicLong(0L)
    private val activeRunIds = ConcurrentHashMap<Long, String>()
    private val lastRunIds = ConcurrentHashMap<Long, String>()

    private fun hasActiveFuture(jobId: Long): Boolean =
        futures[jobId]?.isDone == false

    private fun nextRunId(jobId: Long): String {
        val seq = runSeq.incrementAndGet()
        val shortUuid = UUID.randomUUID().toString().substring(0, 8)
        return "run-$seq-$jobId-$shortUuid"
    }

    /** คืนค่า Job Run ID ที่กำลังรันอยู่ปัจจุบันของ jobId (ถ้าไม่มีจะคืน null) */
    fun currentRunId(jobId: Long): String? = activeRunIds[jobId]

    /** คืนค่า Job Run ID ล่าสุดของ jobId (ทั้งที่กำลังรันหรือเพิ่งจบไป) */
    fun lastRunId(jobId: Long): String? = lastRunIds[jobId]

    /** โหลดรายการ Job ตาม MAC Address ของอุปกรณ์ โดยกรองเฉพาะที่ไม่ได้ปิดใช้งาน (enable != false) */
    fun loadJobs(mac: String): List<Job> =
        jobService.findByMac(mac).filter { it.enable != false }

    /** โหลดรายการ Job ที่เปิดใช้งานทั้งหมดตาม deviceId */
    fun loadJobsByDevice(deviceId: Long): List<Job> =
        jobService.findEnabledByDevice(deviceId)

    /** โหลดรายการ Job ที่เปิดใช้งานทั้งหมดตามชื่อประเภทงาน */
    fun loadJobsByJobType(jobTypeName: String): List<Job> =
        jobService.findEnabledByJobTypeName(jobTypeName)

    /** เริ่มรัน worker ที่สร้างพร้อมแล้วแบบปกติ */
    fun run(worker: JobRunInterface): Boolean {
        return try {
            startIfNotRunning(worker, directRun = false)
        } catch (e: Exception) {
            logger.error("TaskService run failed: ${e.message}")
            false
        }
    }

    /** ตรวจสอบว่า Job นี้กำลังทำงานอยู่หรือไม่จาก job.id */
    fun checkRun(job: Job): Boolean =
        isJobRunning(job.id)

    /** ตรวจสอบว่า Job ของ worker นี้กำลังทำงานอยู่หรือไม่จาก worker.getJobId() */
    fun checkAlreadyRun(worker: JobRunInterface): Boolean =
        isJobRunning(worker.getJobId())

    /** ตรวจสอบความพร้อมก่อนรัน: เปิดใช้งาน, อยู่ในช่วงเวลา, ยังไม่ทำงานอยู่ และรอบก่อนหน้าเสร็จสมบูรณ์แล้ว */
    fun canRun(job: Job): Boolean =
        job.enable != false &&
                checkTimeService.checkTime(job) &&
                !checkRun(job) &&
                !hasActiveFuture(job.id)

    /** โหลด Job ตาม MAC และเริ่มรันตัวที่พร้อม คืนค่าจำนวน Job ที่เริ่มรันได้สำเร็จ */
    fun loadAndRunByMac(mac: String): Int =
        loadJobs(mac).count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ตาม deviceId และเริ่มรันตัวที่พร้อม คืนค่าจำนวน Job ที่เริ่มรันได้สำเร็จ */
    fun loadAndRunByDevice(deviceId: Long): Int =
        loadJobsByDevice(deviceId).count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ตาม jobTypeName และเริ่มรันตัวที่พร้อม คืนค่าจำนวน Job ที่เริ่มรันได้สำเร็จ */
    fun loadAndRunByJobType(jobTypeName: String): Int =
        loadJobsByJobType(jobTypeName).count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภทความชื้นทั้งหมดแบบไม่ซ้ำ id */
    fun loadHumidityJobs(): List<Job> =
        HumidityJobWorker.JOB_TYPE_NAMES
            .flatMap { jobService.findEnabledByJobTypeName(it) }
            .distinctBy { it.id }

    /** โหลดและสั่งรัน Job ประเภทความชื้น คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunHumidityJobs(): Int =
        loadHumidityJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภท ReadHt */
    fun loadReadHtJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(ReadHtJobWorker.JOB_TYPE_NAME)

    /** โหลดและสั่งรัน Job ประเภท ReadHt คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunReadHtJobs(): Int =
        loadReadHtJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภท ReadV */
    fun loadReadVJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(ReadVJobWorker.JOB_TYPE_NAME)

    /** โหลดและสั่งรัน Job ประเภท ReadV คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunReadVJobs(): Int =
        loadReadVJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภท Vtask */
    fun loadVtaskJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(VtaskJobWorker.JOB_TYPE_NAME)

    /** โหลดและสั่งรัน Job ประเภท Vtask คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunVtaskJobs(): Int =
        loadVtaskJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภทความดันทั้งหมดแบบไม่ซ้ำ id */
    fun loadReadPressureJobs(): List<Job> =
        ReadPressureJobWorker.JOB_TYPE_NAMES
            .flatMap { jobService.findEnabledByJobTypeName(it) }
            .distinctBy { it.id }

    /** โหลดและสั่งรัน Job ประเภทความดัน คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunReadPressureJobs(): Int =
        loadReadPressureJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภทอุณหภูมิ (Temp) */
    fun loadTempJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(TempJobWorker.JOB_TYPE_NAME)

    /** โหลดและสั่งรัน Job ประเภทอุณหภูมิ คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunTempJobs(): Int =
        loadTempJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภทควบคุมพอร์ต (Port) */
    fun loadPortJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(PortJobWorker.JOB_TYPE_NAME)

    /** โหลดและสั่งรัน Job ประเภทควบคุมพอร์ต คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunPortJobs(): Int =
        loadPortJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภทตรวจสอบโซลาร์ (SolarCheck) */
    fun loadSolarCheckJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(SolarCheckJobWorker.JOB_TYPE_NAME)

    /** โหลดและสั่งรัน Job ประเภทตรวจสอบโซลาร์ คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunSolarCheckJobs(): Int =
        loadSolarCheckJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job ประเภทโซลาร์หลัก (SolarRun) */
    fun loadSolarJobs(): List<Job> =
        jobService.findEnabledByJobTypeName(SolarRunJobWorker.JOB_TYPE_NAME)

    /** โหลดและสั่งรัน Job ประเภทโซลาร์หลัก คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunSolarJobs(): Int =
        loadSolarJobs().count { job -> canRun(job) && runJob(job) }

    /** โหลด Job พลังงานโซลาร์รายเดือน ทั้งชื่อหลักและชื่อ alias แบบไม่ซ้ำ id */
    fun loadSolarMonthlyEnergyJobs(): List<Job> =
        (jobService.findEnabledByJobTypeName(SolarMonthlyEnergyJobWorker.JOB_TYPE_NAME) +
                jobService.findEnabledByJobTypeName(SolarMonthlyEnergyJobWorker.JOB_TYPE_NAME_ALIAS)).distinctBy { it.id }

    /** โหลดและสั่งรัน Job พลังงานโซลาร์รายเดือน คืนค่าจำนวนที่เริ่มรันได้ */
    fun loadAndRunSolarMonthlyEnergyJobs(): Int =
        loadSolarMonthlyEnergyJobs().count { job -> canRun(job) && runJob(job) }

    /**
     * สั่งรัน Job แบบตรง/บังคับ โดยข้ามการตรวจ enable และ checkTime
     * รอให้รอบก่อนหน้าของ jobId ออกจากระบบก่อน แล้วรีเฟรชข้อมูลก่อนสร้าง DirectRunJobWorker
     */
    fun directRunJob(jobId: Long): DirectRunResponse {
        if (isJobRunning(jobId) || hasActiveFuture(jobId)) {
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

    /** เรียกเมื่อ Job เปลี่ยนสถานะเป็น "waittime" เพื่อให้คิว FIFO ของกลุ่มเดียวกันเริ่มทำงานถัดไปได้ทันที */
    fun notifyGroupQueue(job: Job) {
        notifyGroupQueue(job.groupIdOrNull())
    }

    /** ปลุกคิวของกลุ่มที่ Job ID นี้สังกัดอยู่ */
    fun notifyGroupQueue(jobId: Long) {
        val worker = runningList.find { it.getJobId() == jobId }
        val groupId = worker?.getJob()?.groupIdOrNull() ?: jobService.find(jobId)?.groupIdOrNull()
        notifyGroupQueue(groupId)
    }

    /** ส่งสัญญาณปลุกเธรดที่รออยู่บน condition ของ groupId ที่ระบุ */
    private fun notifyGroupQueue(groupId: Long?) {
        if (groupId == null) return
        val lock = groupLock(groupId)
        val condition = groupCondition(groupId)
        lock.lock()
        try {
            condition.signalAll()
        } finally {
            lock.unlock()
        }
    }

    /** รอให้รอบก่อนหน้าของ job ออกจากระบบ โหลดข้อมูลล่าสุด ตรวจ enable และเวลา แล้วเริ่ม worker */
    private fun runJob(job: Job): Boolean {
        if (checkRun(job) || hasActiveFuture(job.id)) {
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

    /** เริ่มรัน worker แบบ directRun = true ผ่าน startIfNotRunning */
    private fun runForced(worker: JobRunInterface): Boolean {
        return try {
            startIfNotRunning(worker, directRun = true)
        } catch (e: Exception) {
            logger.error("TaskService direct run failed: ${e.message}")
            false
        }
    }

    /** ล็อกตาม jobId เพื่อตรวจ isJobRunning และเรียก startWorker แบบอะตอมมิก ป้องกันการรันซ้ำพร้อมกัน */
    private fun startIfNotRunning(worker: JobRunInterface, directRun: Boolean): Boolean {
        val jobId = worker.getJobId()
        val lock = jobRunLock(jobId)
        lock.lock()
        try {
            if (isJobRunning(jobId) || hasActiveFuture(jobId)) {
                logger.warn("Job $jobId is already running [runId=${activeRunIds[jobId]}]")
                return false
            }
            return startWorker(worker, directRun = directRun)
        } finally {
            lock.unlock()
        }
    }

    /**
     * ลงทะเบียน worker และส่งเข้า virtual thread executor:
     * สร้าง runId -> รอคิวกลุ่ม FIFO (เฉพาะที่มี groupId) -> รัน worker.run() -> ส่งอีเมลแจ้งเตือนใน finally -> อัปเดตสถานะจบและปลุกคิวที่เกี่ยวข้อง
     */
    private fun startWorker(worker: JobRunInterface, directRun: Boolean = false): Boolean {
        pruneFinishedWorkers(worker.getJobId())
        val jobId = worker.getJobId()
        val groupId = worker.getJob().groupIdOrNull()
        val runId = nextRunId(jobId)
        activeRunIds[jobId] = runId
        lastRunIds[jobId] = runId
        worker.setRunId(runId)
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
                logger.warn("Job $jobId [runId=$runId] interrupted: ${e.message}")
                executionError = e
            } catch (e: Exception) {
                logger.error("Job $jobId [runId=$runId] worker failed: ${e.message}", e)
                executionError = e
            } finally {
                val finalState = worker.state()
                val freshJob = jobService.find(jobId) ?: worker.getJob()
                val resolvedGroupId = freshJob.groupIdOrNull() ?: groupId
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
                queuedAt.remove(jobId)
                waitingInGroup.remove(jobId)
                resolvedGroupId?.let { groupQueue(it).remove(jobId) }
                if (activeRunIds[jobId] == runId) {
                    activeRunIds.remove(jobId)
                }
                if (activeRunIds[jobId] == null) {
                    worker.setRunId(null)
                }
                logger.info("Finished job $jobId [runId=$runId], finalState=$finalState")

                lock.lock()
                try {
                    jobRunCondition(jobId).signalAll()
                } finally {
                    lock.unlock()
                }

                notifyGroupQueue(resolvedGroupId)
            }
        }
        futures[jobId] = future
        if (directRun) {
            logger.info("Direct run started job $jobId [runId=$runId]")
        } else {
            logger.info("Started job $jobId [runId=$runId], buffer size ${runningList.size}")
        }
        return true
    }
    /** บันทึกเวลาที่ worker ทำงานเสร็จลง finishedAt และลบ queuedAt */
    private fun markWorkerFinished(jobId: Long) {
        finishedAt[jobId] = System.currentTimeMillis()
        queuedAt.remove(jobId)
    }

    /** ตรวจว่า jobId ยังมี worker ที่ runStatus() เป็น true อยู่หรือไม่ หลังเคลียร์ flag ค้าง */
    private fun isJobRunning(jobId: Long): Boolean {
        clearStaleRunningFlags()
        return runningList.any { it.getJobId() == jobId && it.runStatus() }
    }

    /** เคลียร์ flag runStatus ที่ค้างอยู่เมื่อ Future ของ worker นั้นเสร็จสิ้นไปแล้ว */
    private fun clearStaleRunningFlags() {
        runningList.forEach { worker ->
            val jobId = worker.getJobId()
            if (!worker.runStatus()) return@forEach
            val future = futures[jobId]
            if (future != null && future.isDone) {
                val runId = activeRunIds.remove(jobId)
                logger.warn("Clearing stale running flag for job $jobId [runId=$runId]")
                val groupId = worker.getJob().groupIdOrNull()
                worker.setRun(false)
                markWorkerFinished(jobId)
                waitingInGroup.remove(jobId)
                groupId?.let { groupQueue(it).remove(jobId) }
                signalJobRunExit(jobId)
                notifyGroupQueue(groupId)
            }
        }
    }

    /** ดึงหรือสร้าง ReentrantLock สำหรับซิงโครไนซ์การเริ่มและรอจบของ jobId */
    private fun jobRunLock(jobId: Long): ReentrantLock =
        jobRunMonitors.computeIfAbsent(jobId) { ReentrantLock() }

    /** ดึงหรือสร้าง Condition ของ jobId สำหรับรอจนกว่าจ็อบรอบก่อนหน้าจะออก */
    private fun jobRunCondition(jobId: Long): Condition =
        jobRunConditions.computeIfAbsent(jobId) { jobRunLock(jobId).newCondition() }

    /** ดึงหรือสร้าง ReentrantLock ของกลุ่มตาม groupId */
    private fun groupLock(groupId: Long): ReentrantLock =
        groupLocks.computeIfAbsent(groupId) { ReentrantLock() }

    /** ดึงหรือสร้าง Condition สำหรับรอและปลุกคิวตาม groupId */
    private fun groupCondition(groupId: Long): Condition =
        groupConditions.computeIfAbsent(groupId) { groupLock(groupId).newCondition() }

    /** ดึงหรือสร้างคิว FIFO (ConcurrentLinkedQueue) ของ jobId แยกตาม groupId */
    private fun groupQueue(groupId: Long): ConcurrentLinkedQueue<Long> =
        groupQueues.computeIfAbsent(groupId) { ConcurrentLinkedQueue() }

    /** คืนค่าข้อความลำดับคิวในกลุ่ม เช่น "Queue #1", "Queue #2" */
    private fun queueStateLabel(job: Job): String {
        val groupId = job.groupIdOrNull() ?: return "Queue"
        val queue = groupQueues[groupId] ?: return "Queue"
        val index = queue.indexOf(job.id)
        return if (index >= 0) "Queue #${index + 1}" else "Queue"
    }

    /** บล็อกเธรดรอจนกว่าจ็อบรอบก่อนหน้าของ jobId จะรันเสร็จ */
    private fun waitForJobExit(jobId: Long) {
        val lock = jobRunLock(jobId)
        val condition = jobRunCondition(jobId)
        lock.lock()
        try {
            while (isJobRunning(jobId) || hasActiveFuture(jobId)) {
                logger.info("Job $jobId waiting for previous run to exit [runId=${activeRunIds[jobId]}]")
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

    /** ส่งสัญญาณปลุกเธรดที่กำลังรอ jobId นั้นออกจากระบบ */
    private fun signalJobRunExit(jobId: Long) {
        val lock = jobRunLock(jobId)
        lock.lock()
        try {
            jobRunCondition(jobId).signalAll()
        } finally {
            lock.unlock()
        }
    }

    /** รีเฟรชอ็อบเจกต์ device และ device_id ของรายการพอร์ต */
    private fun refreshPortDevices(ports: List<JobPort>) {
        ports.forEach { port ->
            JobDeviceResolver.resolve(deviceService, port.device, port.device_id)?.let { device ->
                port.device = device
                port.device_id = device.id
            }
        }
    }

    /** รีเฟรชอ็อบเจกต์ device และ device_id ของรายการปั๊ม */
    private fun refreshPumpDevices(pumps: List<JobPump>) {
        pumps.forEach { pump ->
            JobDeviceResolver.resolve(deviceService, pump.device, pump.device_id)?.let { device ->
                pump.device = device
                pump.device_id = device.id
            }
        }
    }

    /** รีเฟรชอ็อบเจกต์ device และ device_id ของรายการเซ็นเซอร์ */
    private fun refreshSensorDevices(sensors: List<JobSensor>) {
        sensors.forEach { sensor ->
            JobDeviceResolver.resolve(deviceService, sensor.device, sensor.device_id)?.let { device ->
                sensor.device = device
                sensor.device_id = device.id
            }
        }
    }

    /** คืนค่าสำเนารายการ worker ปัจจุบันใน runningList */
    fun runningJobs(): List<JobRunInterface> = runningList.toList()

    /** นับจำนวน worker ที่กำลังทำงานอยู่ (runStatus() == true) */
    fun activeCount(): Int = runningList.count { it.runStatus() }

    /** คืนค่าจำนวนรายการทั้งหมดใน runningList */
    fun bufferSize(): Int = runningList.size

    /** อ่านข้อมูลการใช้หน่วยความจำ Heap ของ JVM ปัจจุบัน */
    fun heapMemoryInfo(): HeapMemoryInfo {
        val heap = ManagementFactory.getMemoryMXBean().heapMemoryUsage
        return HeapMemoryInfo(
            usedBytes = heap.used,
            maxBytes = heap.max,
            committedBytes = heap.committed,
        )
    }

    /** สร้าง RunningTasksResponse สำหรับดูภาพรวมงานที่รัน/อยู่ในบัฟเฟอร์ พร้อมตัวกรอง jobTypeName */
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

    /** สั่งหยุดการทำงานของ jobId ที่ระบุ ยกเลิก Future และปลุกผู้รอ/คิวกลุ่มที่เกี่ยวข้อง */
    fun kill(jobId: Long): Boolean {
        val worker = runningList.find { it.getJobId() == jobId } ?: return false
        val runId = activeRunIds.remove(jobId)
        val groupId = worker.getJob().groupIdOrNull()
        worker.setRun(false)
        futures.remove(jobId)?.cancel(true)
        markWorkerFinished(jobId)
        waitingInGroup.remove(jobId)
        groupId?.let { groupQueue(it).remove(jobId) }
        signalJobRunExit(jobId)
        notifyGroupQueue(groupId)
        logger.info("Kill requested for job $jobId [runId=$runId]")
        return true
    }

    /** แปลง JobRunInterface เป็น RunningTaskDto โดยดึงข้อมูล Job/Device ล่าสุดและระบุสถานะ "waittime" หรือ "Queue #n" */
    private fun JobRunInterface.toRunningTaskDto(): RunningTaskDto {
        val job = getJob()
        val fresh = jobService.find(job.id)
        val resolvedJob = fresh ?: job
        val device = JobDeviceResolver.resolve(deviceService, resolvedJob.device, resolvedJob.device_id)
            ?: resolvedJob.device
        val isWaitingQueue = waitingInGroup.contains(resolvedJob.id)
        val currentState = state()?.trim()
        val isWaitTime = currentState?.startsWith("waittime", ignoreCase = true) == true
        val queueLabel = queueStateLabel(resolvedJob)

        val resolvedState = when {
            isWaitTime && isWaitingQueue -> "$currentState ($queueLabel)"
            isWaitTime -> currentState
            isWaitingQueue -> queueLabel
            else -> state()
        }

        return RunningTaskDto(
            jobId = getJobId(),
            jobName = resolvedJob.name,
            description = resolvedJob.description,
            deviceId = device?.id ?: resolvedJob.device_id,
            deviceName = device?.name,
            jobTypeName = resolvedJob.jobtype?.name ?: job.jobtype?.name,
            running = runStatus(),
            state = resolvedState,
            startedAt = startRun() ?: queuedAt[getJobId()],
        )
    }

    /** งานตั้งเวลาเพื่อล้าง flag ค้างและลบ worker ที่จบแล้วออกจากระบบเมื่อพ้น FINISHED_RETENTION_MS */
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
                if (activeRunIds[jobId] == null) {
                    activeRunIds.remove(jobId)
                }
                removedJobIds.add(jobId)
                true
            } else {
                false
            }
        }
        removedJobIds.forEach { signalJobRunExit(it) }
        return runningList.toList()
    }

    /** ลบ worker เก่าของ jobId ที่หยุดทำงานแล้ว (runStatus() == false) ออกก่อนเริ่มรอบใหม่ */
    private fun pruneFinishedWorkers(jobId: Long) {
        if (runningList.removeIf { it.getJobId() == jobId && !it.runStatus() }) {
            signalJobRunExit(jobId)
        }
    }

    /** ปิด executor เมื่อ Spring ทำลาย bean (ตอนปิดแอปพลิเคชัน) */
    @PreDestroy
    fun shutdown() {
        executor.close()
    }

    /** ตรวจว่า worker ปัจจุบันอยู่ในสถานะ "waittime" หรือไม่ */
    private fun JobRunInterface.isWaitingTime(): Boolean =
        state()?.trim()?.startsWith("waittime", ignoreCase = true) == true

    /**
     * ตรวจว่ามี Job อื่นในกลุ่มเดียวกันที่กำลังทำงานอยู่จริงหรือไม่
     * โดยไม่นับ Job ที่อยู่ในคิวรอ (waitingInGroup) และไม่นับ Job ที่อยู่ในสถานะ "waittime"
     */
    private fun isGroupActivelyRunning(groupId: Long, excludeJobId: Long): Boolean {
        return runningList.any { worker ->
            worker.getJobId() != excludeJobId &&
                    worker.getJob().groupIdOrNull() == groupId &&
                    worker.runStatus() &&
                    !waitingInGroup.contains(worker.getJobId()) &&
                    !worker.isWaitingTime()
        }
    }

    /**
     * รอคิวแบบ FIFO ตาม groupId: ต่อท้ายคิว รอจนกว่ากลุ่มจะไม่มี Job active ที่ไม่ใช่ waittime
     * และ job.id เป็นหัวคิว (peek()) จึง poll ออกไปเริ่มทำงาน พร้อมล้างคิวใน finally เสมอ
     */
    private fun waitForGroupExit(job: Job) {
        val groupId = job.groupIdOrNull() ?: return
        val lock = groupLock(groupId)
        val condition = groupCondition(groupId)
        val queue = groupQueue(groupId)

        waitingInGroup.add(job.id)
        if (!queue.contains(job.id)) {
            queue.add(job.id)
        }

        lock.lock()
        try {
            while (true) {
                if (Thread.currentThread().isInterrupted) {
                    return
                }
                if (!isGroupActivelyRunning(groupId, job.id) && queue.peek() == job.id) {
                    queue.poll()
                    break
                }
                try {
                    condition.await(500, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
            }
        } finally {
            queue.remove(job.id)
            waitingInGroup.remove(job.id)
            condition.signalAll()
            lock.unlock()
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(TaskService::class.java)
        private const val FINISHED_RETENTION_MS = 120_000L
    }
}