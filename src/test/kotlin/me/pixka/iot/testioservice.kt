import kotlinx.coroutines.runBlocking
import me.pixka.iot.IotApplication
import me.pixka.iot.config.RestClientConfig
import me.pixka.iot.s.DevicePollingService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest

@SpringBootTest(classes = [IotApplication::class, RestClientConfig::class])
class MultiDevicePollingTest {

    @Autowired
    private lateinit var devicePollingService: DevicePollingService

    @Test
    fun `poll multiple IPs as list`() = runBlocking {
        val targetIps = listOf(
            "192.168.88.52",
            "192.168.88.109",
            "192.168.88.106"
        )

        val results = devicePollingService.fetchFromIps(
            ips = targetIps,
            path = "/"
        )

        assertEquals(targetIps.size, results.size)
        results.forEach { item ->
            println("IP=${item.ip} -> status=${item.status}, error=${item.error}")
        }
    }
}