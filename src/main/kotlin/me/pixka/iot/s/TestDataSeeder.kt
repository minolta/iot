package me.pixka.iot.s

import me.pixka.iot.d.Device
import me.pixka.iot.d.Humidity
import me.pixka.iot.o.TestDataSeedResult
import me.pixka.iot.r.HumidityRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date
import kotlin.math.sin

@Service
class TestDataSeeder(
    private val deviceService: DeviceService,
    private val humidityService: HumidityService,
    private val humidityRepository: HumidityRepository,
) {
    @Transactional
    fun seedHumidityTestData(force: Boolean = false): TestDataSeedResult {
        val device = ensureTestDevice()
        val existing = humidityRepository.countByDevice_id(device.id)

        if (existing > 0 && !force) {
            return TestDataSeedResult(
                deviceId = device.id,
                deviceName = device.name ?: TEST_DEVICE_CODE,
                readingsCreated = 0,
                skipped = true,
                message = "Test device already has $existing humidity readings. Use force=true to reseed.",
            )
        }

        if (force && existing > 0) {
            humidityRepository.deleteByDevice_id(device.id)
        }

        val readings = buildReadings(device.id, hours = 24, intervalMinutes = 10)
        readings.forEach { humidityService.save(it) }

        device.lastcheckin = readings.last().readtime
        device.lastupdate = device.lastcheckin
        deviceService.save(device)

        return TestDataSeedResult(
            deviceId = device.id,
            deviceName = device.name ?: TEST_DEVICE_CODE,
            readingsCreated = readings.size,
            skipped = false,
            message = "Created test device and ${readings.size} humidity readings (every 10 minutes for 24 hours).",
        )
    }

    private fun ensureTestDevice(): Device {
        deviceService.findByMac(TEST_DEVICE_MAC)?.let { return it }
        return deviceService.save(
            Device(
                name = TEST_DEVICE_NAME,
                code = TEST_DEVICE_CODE,
                ip = TEST_DEVICE_IP,
                mac = TEST_DEVICE_MAC,
                description = "Seeded test sensor for humidity chart demos",
                version = "1.0.0-test",
            ),
        )
    }

    private fun buildReadings(deviceId: Long, hours: Int, intervalMinutes: Int): List<Humidity> {
        val intervalMs = intervalMinutes * 60_000L
        val count = hours * 60 / intervalMinutes
        val now = System.currentTimeMillis()
        val readings = ArrayList<Humidity>(count)

        for (index in count downTo 0) {
            val readtime = Date(now - index * intervalMs)
            val phase = index.toDouble() / count.coerceAtLeast(1) * 2.0 * Math.PI
            val humidity = 65.0 + 10.0 * sin(phase)
            val temperature = 25.0 + 3.0 * sin(phase + 1.5)

            readings.add(
                Humidity(
                    device_id = deviceId,
                    h = humidity.toBigDecimal(2),
                    t = temperature.toBigDecimal(2),
                    readtime = readtime,
                ),
            )
        }

        return readings
    }

    private fun Double.toBigDecimal(scale: Int): BigDecimal =
        BigDecimal.valueOf(this).setScale(scale, RoundingMode.HALF_UP)

    companion object {
        const val TEST_DEVICE_NAME = "Test Humidity Sensor"
        const val TEST_DEVICE_CODE = "TEST-HUM-001"
        const val TEST_DEVICE_MAC = "AA:BB:CC:DD:EE:01"
        const val TEST_DEVICE_IP = "192.168.1.100"
    }
}
