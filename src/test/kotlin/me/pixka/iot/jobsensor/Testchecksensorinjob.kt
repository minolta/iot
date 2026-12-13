package me.pixka.iot.jobsensor
import kotlinx.coroutines.runBlocking
import me.pixka.iot.d.Device
import me.pixka.iot.d.JobSensor
import me.pixka.iot.s.DevicePollingService


import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.Test

@SpringBootTest
class LiveSensorRuleTest {

    @Autowired
    private lateinit var service: DevicePollingService

    @Test
    fun `call real devices 88_52 (D5,1) and 88_106 (D5,0)`() = runBlocking {
        val sensors = listOf(
            JobSensor(
                id = 1L,
                name = "D5,0",
                readPath = "/", // ปรับเป็น /status หากอุปกรณ์ใช้ path นี้
                enable = true,
                device = Device().apply { ip = "192.168.88.52" }
            ),
            JobSensor(
                id = 2L,
                name = "D5,0",
                readPath = "/", // ปรับเป็น /status หากอุปกรณ์ใช้ path นี้
                enable = true,
                device = Device().apply { ip = "192.168.88.106" }
            )
        )

        val results = service.pollAndCheckSensors(sensors, defaultPath = "/")

        results.forEach { r ->
            println(
                "IP=${r.ip} | rule=${r.sensorName} | port=${r.port} " +
                        "| expected=${r.expectedValue} | actual=${r.actualValue} " +
                        "| matched=${r.matched} | error=${r.error}"
            )
        }
    }
}