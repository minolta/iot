package me.pixka.iot.d

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class NodeMcuPort(
    @JsonProperty("port") val port: String = "",
    @JsonProperty("pin") val pin: Int = 0,
    @JsonProperty("logic") val logic: String = "LOW",
    @JsonProperty("logic_val") val logicVal: Int = 0,
    @JsonProperty("init_logic") val initLogic: String = "LOW",
    @JsonProperty("init_duration_sec") val initDurationSec: Int = 0,
    @JsonProperty("is_timed") val isTimed: Boolean = false,
    @JsonProperty("remaining_ms") val remainingMs: Long = 0,
    @JsonProperty("remaining_sec") val remainingSec: Double = 0.0
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PortsStatus(
    @JsonProperty("millis") val millis: Long = 0,
    @JsonProperty("ports") val ports: List<NodeMcuPort> = emptyList()
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class NodeMcuStatus(
    @JsonProperty("name") val name: String = "",
    @JsonProperty("ip") val ip: String = "",
    @JsonProperty("mac") val mac: String = "",
    @JsonProperty("ssid") val ssid: String = "",
    @JsonProperty("version") val version: String = "",
    @JsonProperty("signal") val signal: Int = 0,
    @JsonProperty("heap") val heap: Long = 0,
    @JsonProperty("uptime") val uptime: Long = 0,
    @JsonProperty("t") val temperature: Double = 0.0,
    @JsonProperty("h") val humidity: Double = 0.0,
    @JsonProperty("d1") val d1: Int = 0,
    @JsonProperty("d2") val d2: Int = 0,
    @JsonProperty("d3") val d3: Int = 0,
    @JsonProperty("d4") val d4: Int = 0,
    @JsonProperty("d5") val d5: Int = 0,
    @JsonProperty("d6") val d6: Int = 0,
    @JsonProperty("d7") val d7: Int = 0,
    @JsonProperty("d8") val d8: Int = 0,
    @JsonProperty("ports_status") val portsStatus: PortsStatus? = null
) {
    // แปลงกลับเป็น DigitalStatus แบบย่อเมื่อต้องการใช้เฉพาะ d1-d8
    fun toDigitalStatus(): DigitalStatus = DigitalStatus(
        d1 = d1, d2 = d2, d3 = d3, d4 = d4,
        d5 = d5, d6 = d6, d7 = d7, d8 = d8
    )

    // คืนค่า logic_val (0 หรือ 1) ของพอร์ตที่ระบุ เช่น "D5"
    fun getPortValue(portName: String): Int? {
        val normalized = portName.trim().uppercase()

        // 1. ตรวจจาก ports_status.ports ก่อน
        val fromPortsList = portsStatus?.ports
            ?.firstOrNull { it.port.equals(normalized, ignoreCase = true) }
            ?.logicVal
        if (fromPortsList != null) return fromPortsList

        // 2. สำรอง: ตรวจจากฟิลด์ d1 - d8
        return when (normalized) {
            "D1" -> d1
            "D2" -> d2
            "D3" -> d3
            "D4" -> d4
            "D5" -> d5
            "D6" -> d6
            "D7" -> d7
            "D8" -> d8
            else -> null
        }
    }

    // คืนรายชื่อพอร์ตที่กำลังเป็น HIGH (logic_val == 1)
    fun activeHighPorts(): List<String> =
        portsStatus?.ports
            ?.filter { it.port.isNotBlank() && it.logicVal == 1 }
            ?.map { it.port }
            ?: emptyList()

    // ค้นหาข้อมูลพอร์ตตามชื่อ เช่น "D6"
    fun findPort(portName: String): NodeMcuPort? =
        portsStatus?.ports?.firstOrNull { it.port.equals(portName, ignoreCase = true) }
}

data class NodeMcuPollResult(
    val targetIp: String,
    val status: NodeMcuStatus?,
    val error: String? = null
)