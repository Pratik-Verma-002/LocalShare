package app.cwp.localshare.core.files

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.documentfile.provider.DocumentFile
import app.cwp.localshare.core.common.di.IoDispatcher
import app.cwp.localshare.core.common.model.ConflictPolicy
import app.cwp.localshare.core.common.model.FileCategory
import app.cwp.localshare.core.common.model.FileItem
import app.cwp.localshare.core.common.model.StorageInfo
import app.cwp.localshare.core.common.util.FilenameSanitizer
import app.cwp.localshare.core.common.util.MimeUtils
import app.cwp.localshare.core.common.util.Sha256Utils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val totalApkBytes: Long,
    val baseApkPath: String,
    val splitApkPaths: List<String>,
    val isSystemApp: Boolean,
    val lastUpdatedAt: Long
) {
    val isSplitApk: Boolean get() = splitApkPaths.isNotEmpty()
}

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val items: List<FileItem>
)

@Singleton
class FileRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val contentResolver: ContentResolver get() = context.contentResolver

    fun getAppReceivedDirectory(): File =
        File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
            "LocalShare/Received"
        ).apply { mkdirs() }

    fun getAppSentDirectory(): File =
        File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
            "LocalShare/Sent"
        ).apply { mkdirs() }

    fun getTempDirectory(): File =
        File(context.cacheDir, "localshare_temp").apply { mkdirs() }

    suspend fun getStorageInfo(): StorageInfo = withContext(ioDispatcher) {
        val targetDir = context.getExternalFilesDir(null) ?: context.filesDir
        val statFs = StatFs(targetDir.absolutePath)
        val total = statFs.totalBytes
        val available = statFs.availableBytes
        val received = calculateDirSize(getAppReceivedDirectory())
        StorageInfo(
            totalBytes = total,
            availableBytes = available,
            usedBytes = (total - available).coerceAtLeast(0L),
            receivedBytes = received
        )
    }

    private fun calculateDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun queryCategory(category: FileCategory): List<FileItem> = withContext(ioDispatcher) {
        when (category) {
            FileCategory.PHOTOS -> queryMediaStore(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, FileCategory.PHOTOS)
            FileCategory.VIDEOS -> queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, FileCategory.VIDEOS)
            FileCategory.MUSIC -> queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, FileCategory.MUSIC)
            FileCategory.DOWNLOADS -> queryDownloads()
            FileCategory.DOCUMENTS -> queryDocumentsAndArchives(archivesOnly = false)
            FileCategory.ARCHIVES -> queryDocumentsAndArchives(archivesOnly = true)
            FileCategory.RECENT -> queryRecentFiles()
            FileCategory.RECEIVED -> listLocalDirectory(getAppReceivedDirectory(), FileCategory.RECEIVED)
            FileCategory.SENT -> listLocalDirectory(getAppSentDirectory(), FileCategory.SENT)
            FileCategory.APPS -> getInstalledApps().map { app ->
                FileItem(
                    id = "app:${app.packageName}",
                    name = if (app.isSplitApk) "${app.appName}.apks" else "${app.appName}.apk",
                    uriString = Uri.fromFile(File(app.baseApkPath)).toString(),
                    path = app.baseApkPath,
                    relativePath = if (app.isSplitApk) "${app.appName}.apks" else "${app.appName}.apk",
                    sizeBytes = app.totalApkBytes,
                    mimeType = if (app.isSplitApk) "application/zip" else "application/vnd.android.package-archive",
                    lastModified = app.lastUpdatedAt,
                    category = FileCategory.APPS,
                    packageName = app.packageName,
                    versionName = app.versionName,
                    versionCode = app.versionCode,
                    isSplitApk = app.isSplitApk,
                    splitPaths = app.splitApkPaths
                )
            }
            FileCategory.ALL_FILES, FileCategory.FOLDERS -> {
                val combined = mutableListOf<FileItem>()
                combined += listLocalDirectory(getAppReceivedDirectory(), FileCategory.RECEIVED)
                combined += queryRecentFiles()
                combined.distinctBy { it.uriString }.sortedByDescending { it.lastModified }
            }
        }
    }

    private fun queryMediaStore(collectionUri: Uri, category: FileCategory): List<FileItem> {
        val items = mutableListOf<FileItem>()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATE_MODIFIED
        )
        runCatching {
            contentResolver.query(
                collectionUri,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)

                while (cursor.moveToNext() && items.size < 500) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "file_$id"
                    val size = cursor.getLong(sizeCol)
                    val mime = cursor.getString(mimeCol) ?: MimeUtils.guessMimeType(name)
                    val mod = cursor.getLong(modCol) * 1000L
                    val uri = ContentUris.withAppendedId(collectionUri, id)
                    items.add(
                        FileItem(
                            id = uri.toString(),
                            name = name,
                            uriString = uri.toString(),
                            relativePath = name,
                            sizeBytes = size,
                            mimeType = mime,
                            lastModified = mod,
                            category = category
                        )
                    )
                }
            }
        }
        return items
    }

    private suspend fun queryDownloads(): List<FileItem> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return queryMediaStore(MediaStore.Downloads.EXTERNAL_CONTENT_URI, FileCategory.DOWNLOADS)
        }
        @Suppress("DEPRECATION")
        val legacyDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return listLocalDirectory(legacyDir, FileCategory.DOWNLOADS)
    }

    private fun queryDocumentsAndArchives(archivesOnly: Boolean): List<FileItem> {
        val filesUri = MediaStore.Files.getContentUri("external")
        val all = queryMediaStore(filesUri, if (archivesOnly) FileCategory.ARCHIVES else FileCategory.DOCUMENTS)
        val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "rtf", "odt")
        val arcExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2")
        return all.filter { item ->
            val ext = item.name.substringAfterLast('.', "").lowercase()
            if (archivesOnly) ext in arcExts else ext in docExts
        }
    }

    private fun queryRecentFiles(): List<FileItem> {
        val filesUri = MediaStore.Files.getContentUri("external")
        return queryMediaStore(filesUri, FileCategory.RECENT)
            .filter { it.sizeBytes > 0L }
            .take(150)
    }

    suspend fun listLocalDirectory(dir: File, category: FileCategory = FileCategory.ALL_FILES): List<FileItem> =
        withContext(ioDispatcher) {
            if (!dir.exists() || !dir.canRead()) return@withContext emptyList()
            dir.listFiles().orEmpty()
                .filter { !it.name.startsWith(".") }
                .sortedWith(compareByDescending<File> { it.isDirectory }.thenByDescending { it.lastModified() })
                .map { file ->
                    val mime = if (file.isDirectory) "vnd.android.document/directory"
                    else MimeUtils.guessMimeType(file.name)
                    FileItem(
                        id = file.absolutePath,
                        name = file.name,
                        uriString = Uri.fromFile(file).toString(),
                        path = file.absolutePath,
                        relativePath = file.name,
                        sizeBytes = if (file.isDirectory) calculateDirSize(file) else file.length(),
                        mimeType = mime,
                        lastModified = file.lastModified(),
                        isDirectory = file.isDirectory,
                        childCount = if (file.isDirectory) file.listFiles()?.size ?: 0 else 0,
                        category = category
                    )
                }
        }

    suspend fun getInstalledApps(includeSystemApps: Boolean = false): List<InstalledAppInfo> =
        withContext(ioDispatcher) {
            val pm = context.packageManager
            val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
            packages.mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (isSystem && !includeSystemApps) return@mapNotNull null
                val basePath = appInfo.publicSourceDir ?: appInfo.sourceDir ?: return@mapNotNull null
                val baseFile = File(basePath)
                if (!baseFile.exists() || !baseFile.canRead()) return@mapNotNull null
                val splits = appInfo.splitPublicSourceDirs?.filter { File(it).canRead() } ?: emptyList()
                val totalSize = baseFile.length() + splits.sumOf { File(it).length() }
                InstalledAppInfo(
                    packageName = pkgInfo.packageName,
                    appName = pm.getApplicationLabel(appInfo).toString(),
                    versionName = pkgInfo.versionName ?: "1.0",
                    versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
                    totalApkBytes = totalSize,
                    baseApkPath = basePath,
                    splitApkPaths = splits,
                    isSystemApp = isSystem,
                    lastUpdatedAt = pkgInfo.lastUpdateTime
                )
            }.sortedBy { it.appName.lowercase() }
        }

    /**
     * Resolves a FileItem for an installed app. If the app uses Split APKs, packages base + splits
     * into an `.apks` bundle in temporary storage rather than falsely claiming a single APK works.
     */
    suspend fun prepareAppForTransfer(item: FileItem): FileItem = withContext(ioDispatcher) {
        if (!item.isSplitApk || item.splitPaths.isEmpty()) return@withContext item
        val basePath = item.path ?: return@withContext item
        val safeName = FilenameSanitizer.sanitizeFilename(item.name.removeSuffix(".apk").removeSuffix(".apks")) + ".apks"
        val outFile = File(getTempDirectory(), "${UUID.randomUUID()}_$safeName")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
            val allPaths = listOf(basePath) + item.splitPaths
            allPaths.forEachIndexed { idx, apkPath ->
                val f = File(apkPath)
                if (f.exists() && f.canRead()) {
                    val entryName = if (idx == 0) "base.apk" else f.name
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(f).use { input -> input.copyTo(zos, 65536) }
                    zos.closeEntry()
                }
            }
        }
        item.copy(
            name = safeName,
            relativePath = safeName,
            uriString = Uri.fromFile(outFile).toString(),
            path = outFile.absolutePath,
            sizeBytes = outFile.length(),
            mimeType = "application/zip"
        )
    }

    /**
     * Recursively enumerates a Storage Access Framework folder tree, preserving relative paths.
     */
    suspend fun expandSafFolder(treeUri: Uri): Pair<String, List<FileItem>> = withContext(ioDispatcher) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: return@withContext ("Folder" to emptyList())
        val rootName = FilenameSanitizer.sanitizeFilename(rootDoc.name ?: "SharedFolder")
        val collected = mutableListOf<FileItem>()
        fun walk(doc: DocumentFile, prefix: String) {
            for (child in doc.listFiles()) {
                val childName = FilenameSanitizer.sanitizeFilename(child.name ?: "item")
                val rel = "$prefix/$childName"
                if (child.isDirectory) {
                    walk(child, rel)
                } else if (child.isFile) {
                    val mime = child.type ?: MimeUtils.guessMimeType(childName)
                    collected.add(
                        FileItem(
                            id = child.uri.toString(),
                            name = childName,
                            uriString = child.uri.toString(),
                            relativePath = rel,
                            sizeBytes = child.length().coerceAtLeast(0L),
                            mimeType = mime,
                            lastModified = child.lastModified(),
                            category = MimeUtils.categorize(childName, mime)
                        )
                    )
                }
            }
        }
        walk(rootDoc, rootName)
        rootName to collected
    }

    suspend fun listSafDirectory(treeUri: Uri): List<FileItem> = withContext(ioDispatcher) {
        val doc = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        doc.listFiles().map { child ->
            val name = child.name ?: "item"
            val mime = child.type ?: if (child.isDirectory) "vnd.android.document/directory" else MimeUtils.guessMimeType(name)
            FileItem(
                id = child.uri.toString(),
                name = name,
                uriString = child.uri.toString(),
                relativePath = name,
                sizeBytes = child.length().coerceAtLeast(0L),
                mimeType = mime,
                lastModified = child.lastModified(),
                isDirectory = child.isDirectory,
                childCount = if (child.isDirectory) child.listFiles().size else 0,
                category = MimeUtils.categorize(name, mime, child.isDirectory)
            )
        }.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenByDescending { it.lastModified })
    }

    suspend fun resolveUriToFileItem(uri: Uri): FileItem? = withContext(ioDispatcher) {
        if (uri.scheme == "file") {
            val f = File(uri.path ?: return@withContext null)
            if (!f.exists()) return@withContext null
            val mime = MimeUtils.guessMimeType(f.name)
            return@withContext FileItem(
                id = f.absolutePath,
                name = f.name,
                uriString = uri.toString(),
                path = f.absolutePath,
                relativePath = f.name,
                sizeBytes = f.length(),
                mimeType = mime,
                lastModified = f.lastModified(),
                category = MimeUtils.categorize(f.name, mime)
            )
        }
        var name = "shared_file"
        var size = 0L
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (nIdx >= 0) name = c.getString(nIdx) ?: name
                        if (sIdx >= 0) size = c.getLong(sIdx)
                    }
                }
        }
        val mime = contentResolver.getType(uri) ?: MimeUtils.guessMimeType(name)
        FileItem(
            id = uri.toString(),
            name = FilenameSanitizer.sanitizeFilename(name),
            uriString = uri.toString(),
            relativePath = FilenameSanitizer.sanitizeFilename(name),
            sizeBytes = size,
            mimeType = mime,
            lastModified = System.currentTimeMillis(),
            category = MimeUtils.categorize(name, mime)
        )
    }

    suspend fun createTextShareFile(title: String, content: String, extension: String = "txt"): FileItem =
        withContext(ioDispatcher) {
            val safeTitle = FilenameSanitizer.sanitizeFilename(title, "shared_note")
            val filename = if (safeTitle.endsWith(".$extension")) safeTitle else "$safeTitle.$extension"
            val out = File(getTempDirectory(), "${System.currentTimeMillis()}_$filename")
            out.writeText(content)
            val mime = MimeUtils.guessMimeType(filename)
            FileItem(
                id = out.absolutePath,
                name = filename,
                uriString = Uri.fromFile(out).toString(),
                path = out.absolutePath,
                relativePath = filename,
                sizeBytes = out.length(),
                mimeType = mime,
                lastModified = out.lastModified(),
                category = MimeUtils.categorize(filename, mime)
            )
        }

    fun openInputStream(uriString: String): InputStream {
        val uri = Uri.parse(uriString)
        return if (uri.scheme == "file") {
            BufferedInputStream(FileInputStream(File(requireNotNull(uri.path))))
        } else {
            BufferedInputStream(
                requireNotNull(contentResolver.openInputStream(uri)) {
                    "Cannot open URI for reading: $uriString"
                }
            )
        }
    }

    suspend fun computeSha256(uriString: String): String = withContext(ioDispatcher) {
        openInputStream(uriString).use { Sha256Utils.digestStream(it) }
    }

    suspend fun findDuplicates(items: List<FileItem>): List<DuplicateGroup> = withContext(ioDispatcher) {
        items.filter { !it.isDirectory && it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .filterValues { it.size > 1 }
            .flatMap { (size, candidates) ->
                candidates.mapNotNull { item ->
                    val hash = runCatching { computeSha256(item.uriString) }.getOrNull() ?: return@mapNotNull null
                    hash to item
                }.groupBy({ it.first }, { it.second })
                    .filterValues { it.size > 1 }
                    .map { (hash, dupes) -> DuplicateGroup(hash, size, dupes) }
            }
    }

    suspend fun createFolder(parentDir: File, name: String): Result<File> = withContext(ioDispatcher) {
        runCatching {
            val safe = FilenameSanitizer.sanitizeFilename(name, "")
            require(safe.isNotBlank()) { "Invalid folder name" }
            val dir = File(parentDir, safe)
            check(dir.exists() || dir.mkdirs()) { "Unable to create folder $safe" }
            dir
        }
    }

    suspend fun renameLocalFile(file: File, newName: String): Result<File> = withContext(ioDispatcher) {
        runCatching {
            val safe = FilenameSanitizer.sanitizeFilename(newName, "")
            require(safe.isNotBlank()) { "Invalid filename" }
            val target = File(file.parentFile, safe)
            check(!target.exists()) { "A file named $safe already exists" }
            check(file.renameTo(target)) { "Failed to rename ${file.name}" }
            target
        }
    }

    suspend fun copyLocalFile(source: File, destDir: File): Result<File> = withContext(ioDispatcher) {
        runCatching {
            destDir.mkdirs()
            val existing = destDir.list()?.toSet() ?: emptySet()
            val finalName = FilenameSanitizer.generateConflictFreeName(existing, source.name)
            val target = File(destDir, finalName)
            source.copyRecursively(target, overwrite = false)
            target
        }
    }

    suspend fun moveLocalFile(source: File, destDir: File): Result<File> = withContext(ioDispatcher) {
        runCatching {
            val copied = copyLocalFile(source, destDir).getOrThrow()
            check(source.deleteRecursively()) { "Copied but could not remove original file" }
            copied
        }
    }

    suspend fun deleteLocalFile(file: File): Boolean = withContext(ioDispatcher) {
        if (file.exists()) file.deleteRecursively() else false
    }

    suspend fun clearTempFiles(): Long = withContext(ioDispatcher) {
        val temp = getTempDirectory()
        val freed = calculateDirSize(temp)
        temp.listFiles()?.forEach { it.deleteRecursively() }
        freed
    }

    fun toShareableUri(uriString: String): Uri {
        val parsed = Uri.parse(uriString)
        if (parsed.scheme == "file") {
            val file = File(parsed.path ?: "")
            if (file.exists()) {
                return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        }
        return parsed
    }

    /**
     * Atomically commits a verified temporary file into the destination (SAF folder or LocalShare/Received).
     * Never writes to final location until SHA-256 verification has succeeded.
     */
    suspend fun commitVerifiedReceivedFile(
        tempFile: File,
        relativePath: String,
        mimeType: String,
        customTreeUri: String?,
        conflictPolicy: ConflictPolicy,
        autoOrganize: Boolean
    ): Uri = withContext(ioDispatcher) {
        val safeRelative = FilenameSanitizer.sanitizeRelativePath(relativePath)
        val organizedRelative = if (autoOrganize && !safeRelative.contains('/')) {
            val sub = when (MimeUtils.categorize(safeRelative, mimeType)) {
                FileCategory.PHOTOS -> "Photos"
                FileCategory.VIDEOS -> "Videos"
                FileCategory.MUSIC -> "Music"
                FileCategory.APPS -> "Apps"
                FileCategory.DOCUMENTS -> "Documents"
                FileCategory.ARCHIVES -> "Archives"
                else -> "Other"
            }
            "$sub/$safeRelative"
        } else {
            safeRelative
        }

        if (!customTreeUri.isNullOrBlank()) {
            val treeRoot = DocumentFile.fromTreeUri(context, Uri.parse(customTreeUri))
            if (treeRoot != null && treeRoot.canWrite()) {
                val segments = organizedRelative.split('/')
                var parent: DocumentFile = treeRoot
                for (dirName in segments.dropLast(1)) {
                    val found = parent.findFile(dirName)?.takeIf { it.isDirectory }
                    parent = found ?: parent.createDirectory(dirName) ?: parent
                }
                val fileName = segments.last()
                val existing = parent.findFile(fileName)
                val targetDoc = when {
                    existing == null -> parent.createFile(mimeType, fileName)
                    conflictPolicy == ConflictPolicy.SKIP -> return@withContext existing.uri
                    conflictPolicy == ConflictPolicy.REPLACE -> {
                        existing.delete()
                        parent.createFile(mimeType, fileName)
                    }
                    else -> {
                        val existingNames = parent.listFiles().mapNotNull { it.name }.toSet()
                        val uniqueName = FilenameSanitizer.generateConflictFreeName(existingNames, fileName)
                        parent.createFile(mimeType, uniqueName)
                    }
                }
                if (targetDoc != null) {
                    contentResolver.openOutputStream(targetDoc.uri)?.use { out ->
                        BufferedInputStream(FileInputStream(tempFile)).use { inp ->
                            inp.copyTo(out, 65536)
                        }
                    }
                    tempFile.delete()
                    return@withContext targetDoc.uri
                }
            }
        }

        // Default safe storage inside LocalShare/Received (always writable on Android 8..15+)
        val baseDir = getAppReceivedDirectory()
        val desiredTarget = FilenameSanitizer.resolveSafeChild(baseDir, organizedRelative)
        desiredTarget.parentFile?.mkdirs()

        val finalTarget = when {
            !desiredTarget.exists() -> desiredTarget
            conflictPolicy == ConflictPolicy.SKIP -> {
                tempFile.delete()
                return@withContext Uri.fromFile(desiredTarget)
            }
            conflictPolicy == ConflictPolicy.REPLACE -> {
                desiredTarget.delete()
                desiredTarget
            }
            else -> {
                val existing = desiredTarget.parentFile?.list()?.toSet() ?: emptySet()
                val unique = FilenameSanitizer.generateConflictFreeName(existing, desiredTarget.name)
                File(desiredTarget.parentFile, unique)
            }
        }

        if (!tempFile.renameTo(finalTarget)) {
            BufferedInputStream(FileInputStream(tempFile)).use { inp ->
                BufferedOutputStream(FileOutputStream(finalTarget)).use { out ->
                    inp.copyTo(out, 65536)
                }
            }
            tempFile.delete()
        }
        Uri.fromFile(finalTarget)
    }

    suspend fun exportToPublicDownloads(sourceFile: File, mimeType: String): Uri? = withContext(ioDispatcher) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LocalShare")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
            contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { inp -> inp.copyTo(out, 65536) }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            uri
        } else {
            null
        }
    }
}
