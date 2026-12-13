package me.pixka.iot.s

import me.pixka.iot.d.Humidity
import me.pixka.iot.d.JobSensor
import me.pixka.iot.d.Pressure
import me.pixka.iot.d.VoltBatter
import me.pixka.iot.o.SensorReadResult
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.math.BigDecimal
import java.util.Date

@Service
class DeviceSensorReader(
    private val humidityService: HumidityService,
    private val voltBatterService: VoltBatterService,
    private val pressureService: PressureService,
    private val deviceHttp: DeviceHttpClient,
) {
    private val jsonMapper = JsonMapper.builder().findAndAddModules().build()

    fun readSensor(target: JobSensor): SensorReadResult {
        val device = target.device
        val ip = device?.ip?.trim()?.takeIf { it.isNotEmpty() }
        if (ip == null) {
            return errorResult(target, "Sensor device ip is missing")
        }

        val path = target.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: "/"
        val url = "http://$ip$path"

        return try {
            val raw = deviceHttp.getBody(url)
                ?: return errorResult(target, "Empty response from $url")
            val node = jsonMapper.readTree(raw)
            val result = parseReading(target, node, raw)
            if (result.success) {
                persistReading(target, result)
            }
            result
        } catch (e: Exception) {
            logger.error("Failed reading sensor id=${target.id} from $url: ${e.message}")
            errorResult(target, e.message ?: "Read failed")
        }
    }

    private fun parseReading(target: JobSensor, node: JsonNode, raw: String): SensorReadResult {
        val type = target.sensorType?.lowercase() ?: "generic"
        return when (type) {
            "humidity" -> SensorReadResult(
                jobSensorId = target.id,
                deviceId = target.device_id ?: target.device?.id,
                deviceName = target.device?.name,
                sensorType = type,
                success = true,
                h = decimal(node, "h"),
                t = decimal(node, "t", "tmp", "temperature"),
                raw = raw,
            )

            "volt", "voltage", "battery" -> {
                val v = decimal(node, "v", "volt", "voltage")
                val i = decimal(node, "i", "current")
                SensorReadResult(
                    jobSensorId = target.id,
                    deviceId = target.device_id ?: target.device?.id,
                    deviceName = target.device?.name,
                    sensorType = type,
                    success = true,
                    v = v,
                    i = i,
                    p = resolvePower(v, i, decimal(node, "p", "power")),
                    raw = raw,
                )
            }

            "pressure" -> {
                val psi = decimal(node, "psi", "pressure")
                SensorReadResult(
                    jobSensorId = target.id,
                    deviceId = target.device_id ?: target.device?.id,
                    deviceName = target.device?.name,
                    sensorType = type,
                    success = psi != null,
                    psi = psi,
                    raw = raw,
                    error = if (psi == null) "JSON missing psi/pressure field" else null,
                )
            }

            else -> {
                val v = decimal(node, "v", "volt", "voltage")
                val i = decimal(node, "i", "current")
                SensorReadResult(
                    jobSensorId = target.id,
                    deviceId = target.device_id ?: target.device?.id,
                    deviceName = target.device?.name,
                    sensorType = type,
                    success = true,
                    h = decimal(node, "h"),
                    t = decimal(node, "t", "tmp", "temperature"),
                    v = v,
                    i = i,
                    p = resolvePower(v, i, decimal(node, "p", "power")),
                    raw = raw,
                )
            }
        }
    }

    private fun resolvePower(v: BigDecimal?, i: BigDecimal?, p: BigDecimal?): BigDecimal? {
        if (p != null) {
            return p
        }
        if (v != null && i != null) {
            return v.multiply(i)
        }
        return null
    }

    private fun persistReading(target: JobSensor, result: SensorReadResult) {
        val deviceId = result.deviceId ?: return
        val readtime = Date()
        when (target.sensorType?.lowercase()) {
            "humidity" -> {
                if (result.h != null || result.t != null) {
                    humidityService.save(
                        Humidity(
                            device_id = deviceId,
                            h = result.h,
                            t = result.t,
                            readtime = readtime,
                        ),
                    )
                }
            }

            "volt", "voltage", "battery" -> {
                if (result.v != null || result.i != null || result.p != null) {
                    voltBatterService.save(
                        VoltBatter(
                            device_id = deviceId,
                            v = result.v,
                            i = result.i,
                            p = result.p,
                            readtime = readtime,
                        ),
                    )
                }
            }

            "pressure" -> {
                if (result.psi != null) {
                    val desc = target.job?.description
                    val shouldIgnore = desc != null && desc.contains("low,20") && result.psi!!.compareTo(java.math.BigDecimal.TEN) < 0
                    if (!shouldIgnore) {
                        pressureService.save(
                            Pressure(
                                device_id = deviceId,
                                psi = result.psi,
                                readtime = readtime,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun decimal(node: JsonNode, vararg fields: String): BigDecimal? {
        for (field in fields) {
            if (node.has(field) && !node.get(field).isNull) {
                return node.get(field).decimalValue()
            }
        }
        return null
    }

    private fun errorResult(target: JobSensor, message: String): SensorReadResult =
        SensorReadResult(
            jobSensorId = target.id,
            deviceId = target.device_id ?: target.device?.id,
            deviceName = target.device?.name,
            sensorType = target.sensorType,
            success = false,
            error = message,
        )

    companion object {
        private val logger = LoggerFactory.getLogger(DeviceSensorReader::class.java)
    }
}
