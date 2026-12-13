package me.pixka.iot.s


import kotlinx.coroutines.*
import me.pixka.iot.d.*
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import org.springframework.web.client.body

@Service
class DevicePollingService(
    private val restClient: RestClient
) {
    data class ParsedPortRule(
        val port: String,
        val expectedValue: Int
    )

    // แปลงข้อความใน jobSensor.name เช่น "D5,0" -> ParsedPortRule("D5", 0)
    fun parsePortRule(sensorName: String?): ParsedPortRule? {
        if (sensorName.isNullOrBlank()) return null
        val parts = sensorName.split(",", "=", ":")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (parts.size < 2) return null
        val port = parts[0].uppercase()
        val expected = parts[1].toIntOrNull() ?: return null
        return ParsedPortRule(port = port, expectedValue = expected)
    }

    // ตรวจ JobSensor เดียวกับ NodeMcuStatus ที่อ่านมาแล้ว
    fun checkSensorPort(sensor: JobSensor, status: NodeMcuStatus?): SensorPortCheckResult {
        val ip = sensor.device?.ip?.trim().orEmpty()
        val rule = parsePortRule(sensor.name)

        if (rule == null) {
            return SensorPortCheckResult(
                sensorId = sensor.id,
                sensorName = sensor.name,
                ip = ip,
                port = "",
                expectedValue = 0,
                actualValue = null,
                matched = false,
                error = "Invalid format in sensor.name (expected e.g. D5,0)"
            )
        }

        if (status == null) {
            return SensorPortCheckResult(
                sensorId = sensor.id,
                sensorName = sensor.name,
                ip = ip,
                port = rule.port,
                expectedValue = rule.expectedValue,
                actualValue = null,
                matched = false,
                error = "No status received from device"
            )
        }

        val actual = status.getPortValue(rule.port)
        val isMatched = actual != null && actual == rule.expectedValue

        return SensorPortCheckResult(
            sensorId = sensor.id,
            sensorName = sensor.name,
            ip = ip,
            port = rule.port,
            expectedValue = rule.expectedValue,
            actualValue = actual,
            matched = isMatched,
            error = if (actual == null) "Port ${rule.port} not found in status" else null
        )
    }

    suspend fun pollAndCheckSensors(
        sensors: List<JobSensor>,
        defaultPath: String = "/"
    ): List<SensorPortCheckResult> = coroutineScope {
        val activeSensors = sensors
            .filter { it.enable != false }
            .filter { !it.device?.ip.isNullOrBlank() }

        // ดึง status แยกตามคู่ (ip, path) ไม่ให้ยิงซ้ำ URL เดิมหลายรอบ
        val statusByTarget = activeSensors
            .map { sensor ->
                val ip = sensor.device!!.ip!!.trim()
                val path = sensor.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: defaultPath
                val normalizedPath = if (path.startsWith("/")) path else "/$path"
                ip to normalizedPath
            }
            .distinct()
            .map { (ip, normalizedPath) ->
                async {
                    (ip to normalizedPath) to fetchNodeMcuStatus(ip = ip, path = normalizedPath)
                }
            }
            .awaitAll()
            .toMap()

        // คืนผลการตรวจครบทุก JobSensor ตามลำดับเดิม
        activeSensors.map { sensor ->
            val ip = sensor.device!!.ip!!.trim()
            val path = sensor.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: defaultPath
            val normalizedPath = if (path.startsWith("/")) path else "/$path"
            val status = statusByTarget[ip to normalizedPath]
            checkSensorPort(sensor = sensor, status = status)
        }
    }
    private val log = LoggerFactory.getLogger(javaClass)
    // คืนค่า true เฉพาะเมื่อมีผลลัพธ์อย่างน้อย 1 ตัว และทุกตัว matched == true (ไม่มี error)
    fun List<SensorPortCheckResult>.allSensorsValid(): Boolean =
        this.isNotEmpty() && this.all { it.matched && it.error == null }

    // คืนเฉพาะ sensor ที่ยังไม่ตรงเงื่อนไขหรือมี error (เอาไว้ดูว่าตัวไหนพลาด)
    fun List<SensorPortCheckResult>.failedSensors(): List<SensorPortCheckResult> =
        this.filter { !it.matched || it.error != null }
    suspend fun fetchStatusFromIp(ip: String, path: String = "/"): DigitalStatus? =
        withContext(Dispatchers.IO) {
            val url = "http://$ip$path"
            try {
                restClient.get()
                    .uri(url)
                    .retrieve()
                    .body<DigitalStatus>()
            } catch (ex: Exception) {
                log.warn("Failed to read JSON from $url: ${ex.message}")
                null
            }
        }

    suspend fun fetchFromJobSensors(
        sensors: List<JobSensor>,
        defaultPath: String = "/"
    ): List<NodeMcuPollResult> = coroutineScope {
        val activeSensors = sensors
            .filter { it.enable != false }
            .filter { !it.device?.ip.isNullOrBlank() }
            .distinctBy { it.device?.ip?.trim() }

        activeSensors.map { sensor ->
            async {
                val ip = sensor.device!!.ip!!.trim()
                val path = sensor.readPath?.takeIf { it.isNotBlank() } ?: defaultPath
                val status = fetchNodeMcuStatus(ip = ip, path = path)
                NodeMcuPollResult(
                    targetIp = ip,
                    status = status,
                    error = if (status == null) "Failed to read from $ip$path" else null
                )
            }
        }.awaitAll()
    }

    // แปลง List<JobSensor> เป็น List<String> (IP)
    fun extractIps(sensors: List<JobSensor>): List<String> =
        sensors.filter { it.enable != false }
            .mapNotNull { it.device?.ip?.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    suspend fun fetchFromIps(
        ips: List<String>,
        path: String = "/"
    ): List<DeviceStatusResult> = coroutineScope {
        ips.distinct().map { ip ->
            async {
                val url = "http://$ip$path"
                try {
                    val status = withContext(Dispatchers.IO) {
                        restClient.get()
                            .uri(url)
                            .retrieve()
                            .body<DigitalStatus>()
                    }
                    DeviceStatusResult(ip = ip, status = status)
                } catch (ex: Exception) {
                    log.warn("Failed to read JSON from $url: ${ex.message}")
                    DeviceStatusResult(ip = ip, status = null, error = ex.message)
                }
            }
        }.awaitAll()
    }


    suspend fun fetchNodeMcuStatus(ip: String, path: String = "/"): NodeMcuStatus? =
        withContext(Dispatchers.IO) {
            val url = "http://$ip$path"
            try {
                restClient.get()
                    .uri(url)
                    .retrieve()
                    .body<NodeMcuStatus>()
            } catch (ex: Exception) {
                log.warn("Failed to read NodeMCU JSON from $url: ${ex.message}")
                null
            }
        }

    suspend fun fetchNodeMcuFromIps(
        ips: List<String>,
        path: String = "/"
    ): List<NodeMcuPollResult> = coroutineScope {
        ips.distinct().map { ip ->
            async {
                val url = "http://$ip$path"
                try {
                    val status = withContext(Dispatchers.IO) {
                        restClient.get()
                            .uri(url)
                            .retrieve()
                            .body<NodeMcuStatus>()
                    }
                    NodeMcuPollResult(
                        targetIp = ip,
                        status = status,
                        error = if (status == null) "Empty response" else null
                    )
                } catch (ex: Exception) {
                    log.warn("Failed to read NodeMCU JSON from $url: ${ex.message}")
                    NodeMcuPollResult(targetIp = ip, status = null, error = ex.message)
                }
            }
        }.awaitAll()
    }

    // ดึงข้อมูลพอร์ตเฉพาะตัว เช่น "D6" จาก IP ที่ระบุ
    suspend fun fetchPortState(
        ip: String,
        portName: String,
        path: String = "/"
    ): NodeMcuPort? = fetchNodeMcuStatus(ip, path)?.findPort(portName)

    suspend fun fetchNodeStatusFromIp(ip: String, path: String = "/api/status"): DigitalStatus? =
        fetchNodeMcuStatus(ip, path)?.toDigitalStatus()


}