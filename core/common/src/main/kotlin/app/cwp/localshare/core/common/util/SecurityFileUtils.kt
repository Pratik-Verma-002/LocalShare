package app.cwp.localshare.core.common.util

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

object FilenameSanitizer {
    private val INVALID_CHARS = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]")

    /**
     * Sanitizes a single filename, stripping path components and control characters.
     */
    fun sanitizeFilename(rawName: String, fallback: String = "received_file"): String {
        val base = rawName.replace('\\', '/').substringAfterLast('/')
        val cleaned = INVALID_CHARS.replace(base, "_").trim().trim('.')
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") {
            return fallback
        }
        return cleaned.take(240)
    }

    /**
     * Sanitizes a relative path (used for folder transfers) and prevents directory traversal.
     */
    fun sanitizeRelativePath(rawRelativePath: String, fallbackName: String = "file"): String {
        val normalized = rawRelativePath.replace('\\', '/')
        val segments = normalized.split('/')
            .mapNotNull { seg ->
                val trimmed = seg.trim()
                when {
                    trimmed.isEmpty() || trimmed == "." || trimmed == ".." -> null
                    else -> sanitizeFilename(trimmed, "")
                }
            }
            .filter { it.isNotEmpty() }
        return if (segments.isEmpty()) sanitizeFilename(fallbackName) else segments.joinToString("/")
    }

    /**
     * Ensures the resolved target file stays strictly inside [baseDir].
     */
    fun resolveSafeChild(baseDir: File, relativePath: String): File {
        val sanitized = sanitizeRelativePath(relativePath)
        val canonicalBase = baseDir.canonicalFile
        val target = File(canonicalBase, sanitized).canonicalFile
        val basePrefix = canonicalBase.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        require(target.path.startsWith(basePrefix)) {
            "Path traversal blocked for: $relativePath"
        }
        return target
    }

    fun generateConflictFreeName(existingNames: Set<String>, desiredName: String): String {
        val sanitized = sanitizeFilename(desiredName)
        if (sanitized !in existingNames) return sanitized
        val dotIndex = sanitized.lastIndexOf('.')
        val stem = if (dotIndex > 0) sanitized.substring(0, dotIndex) else sanitized
        val ext = if (dotIndex > 0) sanitized.substring(dotIndex) else ""
        var counter = 1
        while (true) {
            val candidate = "$stem ($counter)$ext"
            if (candidate !in existingNames) return candidate
            counter++
        }
    }
}

object Sha256Utils {
    fun digestStream(inputStream: InputStream, bufferSize: Int = 65536): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(bufferSize)
        while (true) {
            val read = inputStream.read(buffer)
            if (read <= 0) break
            md.update(buffer, 0, read)
        }
        return md.digest().toHexString()
    }

    fun digestBytes(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).toHexString()
    }

    fun ByteArray.toHexString(): String =
        joinToString("") { "%02x".format(Locale.US, it) }
}
