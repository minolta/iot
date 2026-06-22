package me.pixka.iot.c

import me.pixka.iot.d.Device
import me.pixka.iot.o.DeviceImportRecord
import me.pixka.iot.o.DeviceImportResult
import me.pixka.iot.o.DeviceIpMapping
import me.pixka.iot.o.DeviceIpUpdateResult
import me.pixka.iot.o.GpioRunRequest
import me.pixka.iot.o.GpioRunResponse
import me.pixka.iot.o.SearchOption
import me.pixka.iot.s.DeviceImportService
import me.pixka.iot.s.DeviceLiveJsonService
import me.pixka.iot.s.DevicePortRunner
import me.pixka.iot.s.DeviceService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue

@RestController
@RequestMapping("/rest/iot/device")
class DeviceControl(
    private val service: DeviceService,
    private val importService: DeviceImportService,
    private val liveJsonService: DeviceLiveJsonService,
    private val devicePortRunner: DevicePortRunner,
) {
    private val objectMapper = jacksonObjectMapper()

    @CrossOrigin
    @PostMapping("/add")
    fun add(@RequestBody device: Device): Device = service.save(device)

    @CrossOrigin
    @PostMapping("/edit")
    fun edit(@RequestBody device: Device): Device =
        service.edit(device) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found")

    @CrossOrigin
    @GetMapping("/get/{id}")
    fun get(@PathVariable id: Long): Device =
        service.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found")

    @CrossOrigin
    @GetMapping("/live-json/{id}")
    fun liveJson(@PathVariable id: Long): Map<String, Any?> = liveJsonService.fetchLiveJson(id)

    @CrossOrigin
    @PostMapping("/restart/{id}")
    fun restart(@PathVariable id: Long): Map<String, String> =
        mapOf("message" to liveJsonService.restart(id))

    @CrossOrigin
    @PostMapping("/gpio-run/{id}")
    fun gpioRun(@PathVariable id: Long, @RequestBody request: GpioRunRequest): GpioRunResponse {
        val device = service.find(id)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found")
        val ip = device.ip?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Device has no IP address")
        val port = request.port.trim()
        if (port.isEmpty()) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "port is required")
        }
        return devicePortRunner.runGpioCall(
            ip = ip,
            port = port,
            value = request.value ?: 1,
            delay = request.delay ?: 0,
            wait = request.wait ?: 0,
            deviceLabel = device.name ?: device.mac ?: ip,
        )
    }

    @CrossOrigin
    @GetMapping("/list")
    fun list(): List<Device> = service.all()

    @CrossOrigin
    @PostMapping("/sn")
    fun search(@RequestBody option: SearchOption): List<Device> =
        service.search(option.search ?: "", option.page, option.limit)

    @CrossOrigin
    @DeleteMapping("/delete/{id}")
    fun delete(@PathVariable id: Long) {
        if (!service.delete(id)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found")
        }
    }

    @CrossOrigin
    @PostMapping("/update-ips")
    fun updateIps(@RequestBody mappings: List<DeviceIpMapping>): DeviceIpUpdateResult =
        service.updateIpsByMac(mappings)

    @CrossOrigin
    @PostMapping("/import")
    fun import(
        @RequestBody records: List<DeviceImportRecord>,
        @RequestParam(required = false, defaultValue = "true") updateExisting: Boolean,
    ): DeviceImportResult = importService.import(records, updateExisting)

    @CrossOrigin
    @PostMapping("/import/file")
    fun importFile(
        @RequestParam("file") file: MultipartFile,
        @RequestParam(required = false, defaultValue = "true") updateExisting: Boolean,
    ): DeviceImportResult {
        if (file.isEmpty) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty")
        }
        return try {
            val records = objectMapper.readValue<List<DeviceImportRecord>>(file.inputStream)
            importService.import(records, updateExisting)
        } catch (e: Exception) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid import file: ${e.message}")
        }
    }
}
