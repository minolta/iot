package me.pixka.iot.o

data class HeapMemoryInfo(
    val usedBytes: Long,
    val maxBytes: Long,
    val committedBytes: Long,
)
