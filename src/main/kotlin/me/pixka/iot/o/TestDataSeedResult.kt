package me.pixka.iot.o

data class TestDataSeedResult(
    val deviceId: Long,
    val deviceName: String,
    val readingsCreated: Int,
    val skipped: Boolean,
    val message: String,
)
