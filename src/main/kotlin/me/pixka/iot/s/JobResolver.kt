package me.pixka.iot.s

import me.pixka.iot.d.Job

fun interface JobResolver {
    fun resolve(jobId: Long): Job?
}
