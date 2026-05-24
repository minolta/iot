package me.pixka.iot.o

import com.fasterxml.jackson.annotation.JsonFormat
import java.util.Date

data class RunningTaskDto(
    val jobId: Long,
    val jobName: String? = null,
    val description: String? = null,
    val deviceId: Long? = null,
    val deviceName: String? = null,
    val jobTypeName: String? = null,
    val running: Boolean = false,
    val state: String? = null,
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", timezone = "UTC")
    val startedAt: Date? = null,
)

data class RunningTasksResponse(
    val activeCount: Int,
    val bufferSize: Int,
    val heapMemory: HeapMemoryInfo,
    val tasks: List<RunningTaskDto>,
)
