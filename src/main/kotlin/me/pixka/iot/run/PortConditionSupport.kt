package me.pixka.iot.run

import me.pixka.iot.o.PortJobCondition

internal object PortConditionSupport {
    fun conditionsMatch(actualPorts: Map<String, Int>, conditions: List<PortJobCondition>): Boolean =
        conditions.all { condition ->
            val actual = actualPorts.entries
                .find { it.key.equals(condition.port, ignoreCase = true) }
                ?.value
            actual != null && actual == condition.expectedValue
        }

    fun evaluateConditionExpression(actualPorts: Map<String, Int>, rawCondition: String?): Boolean {
        if (rawCondition.isNullOrBlank()) return true

        if (rawCondition.contains("|")) {
            val parts = rawCondition.split("|")
            val anyMatched = parts.any { part ->
                val conditions = PortJobConditionParser.parse(part)
                conditions.isNotEmpty() && conditionsMatch(actualPorts, conditions)
            }
            if (anyMatched) return true
            val directConditions = PortJobConditionParser.parse(rawCondition)
            return directConditions.isNotEmpty() && conditionsMatch(actualPorts, directConditions)
        }

        if (rawCondition.contains("&")) {
            val parts = rawCondition.split("&")
            return parts.all { part ->
                val conditions = PortJobConditionParser.parse(part)
                conditions.isNotEmpty() && conditionsMatch(actualPorts, conditions)
            }
        }

        val conditions = PortJobConditionParser.parse(rawCondition)
        if (conditions.isEmpty()) return true
        return conditionsMatch(actualPorts, conditions)
    }

    fun extractRequestedPorts(rawCondition: String?): Set<String> {
        if (rawCondition.isNullOrBlank()) return emptySet()
        val ports = mutableSetOf<String>()
        val direct = PortJobConditionParser.parse(rawCondition)
        ports.addAll(direct.map { it.port })
        if (rawCondition.contains("|")) {
            rawCondition.split("|").forEach { part ->
                ports.addAll(PortJobConditionParser.parse(part).map { it.port })
            }
        }
        if (rawCondition.contains("&")) {
            rawCondition.split("&").forEach { part ->
                ports.addAll(PortJobConditionParser.parse(part).map { it.port })
            }
        }
        return ports
    }

    fun formatConditions(conditions: List<PortJobCondition>): String =
        conditions.joinToString(", ") { condition ->
            val base = "${condition.port}=${condition.expectedValue}"
            condition.config?.let { "$base|$it" } ?: base
        }

    fun checkJobPortConditions(
        job: me.pixka.iot.d.Job,
        sensors: List<me.pixka.iot.d.JobSensor>,
        deviceService: me.pixka.iot.s.DeviceService,
        portStatusReader: me.pixka.iot.s.DevicePortStatusReader?,
        jobLog: JobRunLogger? = null,
        onStateChange: ((String) -> Unit)? = null,
    ): Boolean {
        sensors.filter { it.enable != false }.forEach { sensor ->
            val isIoType = sensor.sensorType?.lowercase()?.let { it == "i/o" || it == "io" } == true
            val requestedPorts = extractRequestedPorts(sensor.name)
            if (isIoType || requestedPorts.isNotEmpty()) {
                val device = JobDeviceResolver.resolve(deviceService, sensor.device, sensor.device_id) ?: sensor.device
                if (device == null) {
                    val state = "error: sensor device missing for condition ${sensor.name}"
                    onStateChange?.invoke(state)
                    jobLog?.error("Job id=${job.id} failed - device missing for sensor condition ${sensor.name}", state)
                    return false
                }
                sensor.device = device
                sensor.device_id = device.id

                if (portStatusReader == null) {
                    val state = "error: port status reader missing"
                    onStateChange?.invoke(state)
                    jobLog?.error("Job id=${job.id} failed - port status reader missing", state)
                    return false
                }

                val path = sensor.readPath?.trim()?.takeIf { it.isNotEmpty() } ?: "/"
                val state = "read port status ${sensor.name} dev#${device.id} ip=${device.ip}"
                onStateChange?.invoke(state)
                jobLog?.info(
                    "Job id=${job.id} checking port condition ${sensor.name} dev#${device.id} ip=${device.ip} path=$path",
                    state,
                )

                val status = portStatusReader.readPortStatus(device, path, requestedPorts)
                if (!status.success) {
                    val errState = "error: ${status.error}"
                    onStateChange?.invoke(errState)
                    jobLog?.warn(
                        "Job id=${job.id} failed reading port status for sensor ${sensor.name} dev#${device.id} error=${status.error}",
                        errState,
                    )
                    return false
                }

                val matched = evaluateConditionExpression(status.ports, sensor.name)
                jobLog?.info(
                    "Job id=${job.id} sensor ${sensor.name} port status actual=${status.ports} matched=$matched",
                    state,
                )

                if (!matched) {
                    return false
                }
            }
        }

        val descConditions = PortJobConditionParser.parse(job.description)
        if (descConditions.isNotEmpty()) {
            val device = JobDeviceResolver.resolve(deviceService, job.device, job.device_id) ?: job.device
            if (device == null) {
                val state = "error: job device missing for port condition"
                onStateChange?.invoke(state)
                jobLog?.error("Job id=${job.id} failed - job device missing for port condition", state)
                return false
            }
            job.device = device
            job.device_id = device.id

            if (portStatusReader == null) {
                val state = "error: port status reader missing"
                onStateChange?.invoke(state)
                jobLog?.error("Job id=${job.id} failed - port status reader missing", state)
                return false
            }

            val statusUrl = "http://${device.ip?.trim() ?: "?"}/"
            val state = "read port status dev#${device.id} ip=${device.ip}"
            onStateChange?.invoke(state)
            jobLog?.info("Job id=${job.id} checking description port conditions dev#${device.id} url=$statusUrl", state)

            val status = portStatusReader.readPortStatus(device)
            if (!status.success) {
                val errState = "error: ${status.error}"
                onStateChange?.invoke(errState)
                jobLog?.warn("Job id=${job.id} failed reading port status dev#${device.id} error=${status.error}", errState)
                return false
            }

            val matched = evaluateConditionExpression(status.ports, job.description)
            jobLog?.info("Job id=${job.id} description port status actual=${status.ports} matched=$matched", state)
            if (!matched) {
                return false
            }
        }

        return true
    }

    fun isConditionSensor(sensor: me.pixka.iot.d.JobSensor): Boolean {
        val isIoType = sensor.sensorType?.lowercase()?.let { it == "i/o" || it == "io" } == true
        return isIoType || extractRequestedPorts(sensor.name).isNotEmpty()
    }
}
