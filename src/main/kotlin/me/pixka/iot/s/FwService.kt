package me.pixka.iot.s

import me.pixka.iot.config.FwProperties
import me.pixka.iot.d.FwApp
import me.pixka.iot.d.FwRelease
import me.pixka.iot.o.SearchOption
import me.pixka.iot.r.FwAppRepository
import me.pixka.iot.r.FwReleaseRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
@Service
class FwService(
    private val fwAppRepository: FwAppRepository,
    private val fwReleaseRepository: FwReleaseRepository,
    private val properties: FwProperties,
) {
    fun findOrCreateApp(appName: String): FwApp {
        val normalized = appName.trim()
        if (normalized.isEmpty()) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "App name is required")
        }
        return fwAppRepository.findByName(normalized)
            ?: fwAppRepository.save(FwApp(name = normalized))
    }

    fun findAppByName(appName: String): FwApp? =
        fwAppRepository.findByName(appName.trim())

    fun listApps(): List<FwApp> = fwAppRepository.findAll().sortedBy { it.name?.lowercase() }

    fun searchApps(term: String): List<FwApp> {
        val trimmed = term.trim()
        return if (trimmed.isEmpty()) {
            listApps()
        } else {
            fwAppRepository.searchByName(trimmed)
        }
    }

    fun searchReleases(option: SearchOption): List<FwRelease> {
        val page = (option.page ?: 0).toInt().coerceAtLeast(0)
        val limit = (option.limit ?: 50).toInt().coerceIn(1, 500)
        val term = option.search?.trim().orEmpty()
        return if (term.isEmpty()) {
            fwReleaseRepository.findAll(PageRequest.of(page, limit)).content
        } else {
            fwReleaseRepository.searchByAppName(term, PageRequest.of(page, limit))
        }
    }

    fun latestRelease(appId: Long): FwRelease? =
        fwReleaseRepository.findTop1ByApp_idOrderByIdDesc(appId)

    fun newerRelease(appId: Long, currentVer: Int): FwRelease? =
        fwReleaseRepository.findTop1ByApp_idAndVerGreaterThanOrderByIdDesc(appId, currentVer)

    fun upload(file: MultipartFile, appName: String, version: Int): FwRelease {
        if (file.isEmpty) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Firmware file is empty")
        }
        if (version < 0) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Version must be >= 0")
        }

        val app = findOrCreateApp(appName)
        val storageDir = File(properties.storageDir)
        if (!storageDir.exists() && !storageDir.mkdirs()) {
            throw ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Cannot create firmware directory")
        }

        val safeApp = app.name?.trim().orEmpty().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val fileName = "$safeApp.$version"
        val target = File(storageDir, fileName)
        file.inputStream.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }

        val bytes = Files.readAllBytes(target.toPath())
        val checksum = md5Hex(bytes)

        val release = FwRelease(
            ver = version,
            name = target.absolutePath,
            app = app,
            crc = checksum,
        )
        val saved = fwReleaseRepository.save(release)
        logger.info("Uploaded firmware app=$safeApp ver=$version path=${target.absolutePath} crc=$checksum")
        return saved
    }

    fun delete(id: Long) {
        val release = fwReleaseRepository.findById(id).orElseThrow {
            ResponseStatusException(HttpStatus.NOT_FOUND, "Firmware release not found")
        }
        val path = release.name?.trim().orEmpty()
        if (path.isNotEmpty()) {
            try {
                val file = File(path)
                if (file.exists() && file.isFile) {
                    if (file.delete()) {
                        logger.info("Deleted firmware file from disk: $path")
                    } else {
                        logger.warn("Could not delete firmware file from disk: $path")
                    }
                }
            } catch (e: Exception) {
                logger.error("Error deleting firmware file $path: ${e.message}", e)
            }
        }
        fwReleaseRepository.delete(release)
        logger.info("Deleted firmware release id=$id app=${release.app?.name} ver=${release.ver}")
    }


    fun resolveFile(release: FwRelease): File {
        val path = release.name?.trim().orEmpty()
        if (path.isEmpty()) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Firmware file path missing")
        }
        val file = File(path)
        if (!file.isFile) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Firmware file not found: $path")
        }
        return file
    }

    private fun md5Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5").digest(bytes)
        return digest.joinToString("") { "%02X".format(it) }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(FwService::class.java)
    }
}
