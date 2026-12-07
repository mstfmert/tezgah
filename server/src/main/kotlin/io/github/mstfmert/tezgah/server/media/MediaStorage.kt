package io.github.mstfmert.tezgah.server.media

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.deleteIfExists
import kotlin.io.path.isRegularFile

/**
 * Where processed photos live. The local implementation serves files from disk; an S3/R2
 * implementation with a CDN in front drops in behind the same interface.
 */
interface MediaStorage {
    fun put(key: String, bytes: ByteArray, contentType: String)
    fun delete(key: String)

    /** Local file for a key, for storages that serve files themselves; null for unknown keys. */
    fun localFile(key: String): Path?
    fun url(key: String): String
}

class LocalMediaStorage(private val dir: Path) : MediaStorage {
    init {
        Files.createDirectories(dir)
    }

    override fun put(key: String, bytes: ByteArray, contentType: String) {
        val target = resolve(key) ?: error("Invalid media key")
        Files.createDirectories(target.parent)
        // Write to a temp file and move, so a reader never sees half a file.
        val temp = Files.createTempFile(target.parent, "upload", ".tmp")
        Files.write(temp, bytes)
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun delete(key: String) {
        resolve(key)?.deleteIfExists()
    }

    override fun localFile(key: String): Path? = resolve(key)?.takeIf { it.isRegularFile() }

    override fun url(key: String): String = "/media/$key"

    /** Only keys the server itself generates are accepted, so a request can never escape the directory. */
    private fun resolve(key: String): Path? = if (KEY.matches(key)) dir.resolve(key) else null

    companion object {
        val KEY = Regex("^p/[0-9a-f]{2}/[0-9a-f-]{36}_(l|t)\\.jpg$")
    }
}
