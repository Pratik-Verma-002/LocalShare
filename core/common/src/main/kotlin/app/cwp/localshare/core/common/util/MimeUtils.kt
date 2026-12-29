package app.cwp.localshare.core.common.util

import app.cwp.localshare.core.common.model.FileCategory
import java.util.Locale

object MimeUtils {
    private val EXTENSION_TO_MIME = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "heic" to "image/heic",
        "mp4" to "video/mp4",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "flac" to "audio/flac",
        "aac" to "audio/aac",
        "m4a" to "audio/mp4",
        "ogg" to "audio/ogg",
        "pdf" to "application/pdf",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "txt" to "text/plain",
        "csv" to "text/csv",
        "json" to "application/json",
        "xml" to "application/xml",
        "md" to "text/markdown",
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "apk" to "application/vnd.android.package-archive",
        "apks" to "application/zip",
        "vcf" to "text/vcard"
    )

    fun guessMimeType(filename: String, fallback: String = "application/octet-stream"): String {
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.US)
        return EXTENSION_TO_MIME[ext] ?: fallback
    }

    fun categorize(filename: String, mimeType: String, isDirectory: Boolean = false): FileCategory {
        if (isDirectory) return FileCategory.FOLDERS
        val lowerMime = mimeType.lowercase(Locale.US)
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            lowerMime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic") -> FileCategory.PHOTOS
            lowerMime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov", "avi") -> FileCategory.VIDEOS
            lowerMime.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "aac", "m4a", "ogg", "opus") -> FileCategory.MUSIC
            ext in setOf("apk", "apks", "xapk") || lowerMime == "application/vnd.android.package-archive" -> FileCategory.APPS
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2") -> FileCategory.ARCHIVES
            ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "rtf", "odt") ||
                lowerMime.startsWith("text/") || lowerMime.contains("pdf") || lowerMime.contains("document") ||
                lowerMime.contains("sheet") || lowerMime.contains("presentation") -> FileCategory.DOCUMENTS
            else -> FileCategory.ALL_FILES
        }
    }
}
