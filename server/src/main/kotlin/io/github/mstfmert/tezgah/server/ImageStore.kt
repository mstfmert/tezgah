package io.github.mstfmert.tezgah.server

import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.deleteIfExists
import kotlin.io.path.isRegularFile

/** Stores uploaded photos on disk under random names. Only real JPEG, PNG and WebP files are accepted. */
class ImageStore(private val dir: Path) {
    init {
        Files.createDirectories(dir)
    }

    enum class Type(val extension: String, val contentType: String) {
        JPEG("jpg", "image/jpeg"), PNG("png", "image/png"), WEBP("webp", "image/webp")
    }

    fun save(bytes: ByteArray): String {
        val type = detect(bytes) ?: throw ApiException.badRequest("Only JPEG, PNG or WebP images are accepted")
        val name = "${UUID.randomUUID()}.${type.extension}"
        Files.write(dir.resolve(name), bytes)
        return name
    }

    /** Resolves a stored file by name; null for unknown or suspicious names (no path traversal). */
    fun resolve(name: String): Path? {
        if (!NAME.matches(name)) return null
        return dir.resolve(name).takeIf { it.isRegularFile() }
    }

    fun delete(name: String) {
        resolve(name)?.deleteIfExists()
    }

    companion object {
        const val MAX_BYTES = 5 * 1024 * 1024
        private val NAME = Regex("^[0-9a-f-]{36}\\.(jpg|png|webp)$")

        fun detect(b: ByteArray): Type? = when {
            b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte() -> Type.JPEG
            b.size >= 8 && b.copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) -> Type.PNG
            b.size >= 12 && String(b, 0, 4, Charsets.US_ASCII) == "RIFF" && String(b, 8, 4, Charsets.US_ASCII) == "WEBP" -> Type.WEBP
            else -> null
        }

        fun contentTypeFor(name: String): String =
            Type.entries.firstOrNull { name.endsWith(".${it.extension}") }?.contentType ?: "application/octet-stream"
    }
}
