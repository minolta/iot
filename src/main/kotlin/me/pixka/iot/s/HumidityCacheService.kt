package me.pixka.iot.s

import java.util.concurrent.ConcurrentHashMap
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/**
 * แคชเก็บค่าความชื้น (h) และอุณหภูมิ (t) จากเซ็นเซอร์ใน Job
 * พร้อมเวลาหมดอายุ (TTL) และลบค่าที่หมดอายุออกโดยอัตโนมัติ
 */
@Service
class HumidityCacheService(
    @param:Value("\${iot.cache.humidity-ttl-ms:60000}")
    private val defaultTtlMs: Long = 60_000L,
) {
    /**
     * ข้อมูลความชื้น (h) และอุณหภูมิ (t) ต่อ 1 รายการที่แคชไว้
     */
    data class SensorHtEntry(
        val jobId: Long,
        val sensorKey: String,
        val humidity: Double?,
        val temperature: Double?,
        val updatedAtMillis: Long,
        val expiresAtMillis: Long,
    ) {
        /** ตรวจสอบว่าข้อมูลนี้หมดอายุแล้วหรือยัง ณ เวลาปัจจุบัน (มิลลิวินาที) */
        fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
            nowMillis >= expiresAtMillis
    }

    private data class CacheKey(
        val jobId: Long,
        val sensorKey: String,
    )

    private val entries = ConcurrentHashMap<CacheKey, SensorHtEntry>()

    /**
     * บันทึกหรืออัปเดตค่า h และ t ของเซ็นเซอร์ใน Job พร้อมกำหนดเวลาหมดอายุ (ttlMs)
     */
    fun put(
        jobId: Long,
        sensorKey: String,
        humidity: Double?,
        temperature: Double?,
        ttlMs: Long = defaultTtlMs,
        nowMillis: Long = System.currentTimeMillis(),
    ): SensorHtEntry {
        val safeTtl = ttlMs.coerceAtLeast(0L)
        val entry = SensorHtEntry(
            jobId = jobId,
            sensorKey = sensorKey,
            humidity = humidity,
            temperature = temperature,
            updatedAtMillis = nowMillis,
            expiresAtMillis = nowMillis + safeTtl,
        )
        entries[CacheKey(jobId, sensorKey)] = entry
        logger.debug(
            "Cached h={}, t={} for jobId={}, sensorKey={}, ttlMs={}",
            humidity,
            temperature,
            jobId,
            sensorKey,
            safeTtl,
        )
        return entry
    }

    /**
     * บันทึกค่า h และ t โดยรับอ็อบเจกต์ JobSensor โดยตรง
     */
    fun putFromSensor(
        jobId: Long,
        sensor: Any,
        humidity: Double?,
        temperature: Double?,
        ttlMs: Long = defaultTtlMs,
        nowMillis: Long = System.currentTimeMillis(),
    ): SensorHtEntry {
        val key = resolveSensorKey(sensor)
        return put(
            jobId = jobId,
            sensorKey = key,
            humidity = humidity,
            temperature = temperature,
            ttlMs = ttlMs,
            nowMillis = nowMillis,
        )
    }

    /**
     * อ่านข้อมูล h และ t ที่ยังไม่หมดอายุจากอ็อบเจกต์ sensor ที่ผูกกับ jobId
     */
    fun getFromSensor(
        jobId: Long,
        sensor: Any,
        nowMillis: Long = System.currentTimeMillis(),
    ): SensorHtEntry? {
        val key = resolveSensorKey(sensor)
        return get(jobId = jobId, sensorKey = key, nowMillis = nowMillis)
    }

    /**
     * อ่านข้อมูลของ (jobId, sensorKey) หากหมดอายุจะลบออกทันทีและคืนค่า null
     */
    fun get(
        jobId: Long,
        sensorKey: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): SensorHtEntry? {
        val key = CacheKey(jobId, sensorKey)
        val entry = entries[key] ?: return null
        if (entry.isExpired(nowMillis)) {
            entries.remove(key, entry)
            logger.debug("Expired entry removed on read: jobId={}, sensorKey={}", jobId, sensorKey)
            return null
        }
        return entry
    }

    /**
     * ดึงข้อมูลล่าสุดที่ยังไม่หมดอายุของ jobId นี้ (กรณีมีหลายเซ็นเซอร์ใน job จะเลือกตัวที่อัปเดตล่าสุด)
     */
    fun getLatestByJob(
        jobId: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): SensorHtEntry? {
        evictExpired(nowMillis)
        return entries.values
            .asSequence()
            .filter { it.jobId == jobId && !it.isExpired(nowMillis) }
            .maxByOrNull { it.updatedAtMillis }
    }

    /**
     * ดึงรายการค่า h และ t ที่ยังไม่หมดอายุทั้งหมดของ jobId นี้
     */
    fun getAllByJob(
        jobId: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<SensorHtEntry> {
        evictExpired(nowMillis)
        return entries.values
            .filter { it.jobId == jobId && !it.isExpired(nowMillis) }
            .sortedBy { it.sensorKey }
    }

    /** อ่านค่าความชื้น (h) ล่าสุดที่ยังไม่หมดอายุของ jobId */
    fun getHumidity(jobId: Long, sensorKey: String? = null): Double? {
        val entry = if (sensorKey != null) {
            get(jobId, sensorKey)
        } else {
            getLatestByJob(jobId)
        }
        return entry?.humidity
    }

    /** อ่านค่าอุณหภูมิ (t) ล่าสุดที่ยังไม่หมดอายุของ jobId */
    fun getTemperature(jobId: Long, sensorKey: String? = null): Double? {
        val entry = if (sensorKey != null) {
            get(jobId, sensorKey)
        } else {
            getLatestByJob(jobId)
        }
        return entry?.temperature
    }

    /** ลบข้อมูลของ (jobId, sensorKey) ออกจากแคชทันที */
    fun remove(jobId: Long, sensorKey: String): Boolean {
        return entries.remove(CacheKey(jobId, sensorKey)) != null
    }

    /** ลบข้อมูลทั้งหมดที่ผูกกับ jobId ออกจากแคช */
    fun removeByJob(jobId: Long): Int {
        val keysToRemove = entries.keys.filter { it.jobId == jobId }
        var removed = 0
        keysToRemove.forEach { key ->
            if (entries.remove(key) != null) {
                removed++
            }
        }
        return removed
    }

    /** ล้างข้อมูลทั้งหมดในแคช */
    fun clear() {
        entries.clear()
    }

    /** คืนค่าจำนวนรายการที่ยังไม่หมดอายุในแคชปัจจุบัน */
    fun size(nowMillis: Long = System.currentTimeMillis()): Int {
        evictExpired(nowMillis)
        return entries.size
    }

    /**
     * กวาดลบรายการที่หมดอายุทั้งหมดออกจากแคช คืนค่าจำนวนรายการที่ถูกลบ
     */
    fun evictExpired(nowMillis: Long = System.currentTimeMillis()): Int {
        var evictedCount = 0
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val (key, entry) = iterator.next()
            if (entry.isExpired(nowMillis)) {
                if (entries.remove(key, entry)) {
                    evictedCount++
                }
            }
        }
        if (evictedCount > 0) {
            logger.debug("Evicted {} expired humidity/temperature cache entries", evictedCount)
        }
        return evictedCount
    }

    /**
     * งานตั้งเวลาคอยลบค่าที่หมดอายุออกจากแคชอัตโนมัติ
     */
    @Scheduled(
        fixedDelayString = "\${iot.cache.humidity-evict-delay-ms:10000}",
        initialDelay = 5_000,
    )
    fun scheduledEvictExpired() {
        evictExpired()
    }

    /** พยายามสร้าง sensorKey ที่เสถียรจากอ็อบเจกต์ sensor */
    private fun resolveSensorKey(sensor: Any): String {
        val candidateNames = listOf("id", "mac", "code", "name")
        for (name in candidateNames) {
            val value = readProperty(sensor, name)
            if (value != null && value.toString().isNotBlank()) {
                return "$name:${value}"
            }
        }
        return "obj:${System.identityHashCode(sensor)}"
    }

    private fun readProperty(target: Any, propName: String): Any? {
        return try {
            val member = target::class.members.firstOrNull { it.name == propName }
            member?.call(target)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(HumidityCacheService::class.java)
    }
}