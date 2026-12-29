package app.cwp.localshare.core.common.util

import app.cwp.localshare.core.common.model.FileCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.io.path.createTempDirectory

class SecurityFileUtilsTest {

    @Test
    fun `sanitizeFilename strips traversal and illegal chars`() {
        assertEquals("passwd", FilenameSanitizer.sanitizeFilename("../../etc/passwd"))
        assertEquals("my_file_.txt", FilenameSanitizer.sanitizeFilename("my<file>.txt"))
        assertEquals("received_file", FilenameSanitizer.sanitizeFilename(".."))
    }

    @Test
    fun `sanitizeRelativePath removes parent directory escapes`() {
        val sanitized = FilenameSanitizer.sanitizeRelativePath("Photos/../../secret/img.jpg")
        assertEquals("Photos/secret/img.jpg", sanitized)
        assertFalse(sanitized.contains(".."))
    }

    @Test
    fun `resolveSafeChild keeps target inside base directory`() {
        val base = createTempDirectory("ls_test").toFile()
        try {
            val target = FilenameSanitizer.resolveSafeChild(base, "Folder/../Sub/doc.pdf")
            assertTrue(target.canonicalPath.startsWith(base.canonicalPath + File.separator))
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun `generateConflictFreeName appends incremental index`() {
        val existing = setOf("report.pdf", "report (1).pdf")
        assertEquals("report (2).pdf", FilenameSanitizer.generateConflictFreeName(existing, "report.pdf"))
        assertEquals("notes.txt", FilenameSanitizer.generateConflictFreeName(existing, "notes.txt"))
    }

    @Test
    fun `sha256 digestStream matches expected hash`() {
        val data = "LocalShare-CWP".toByteArray()
        val streamHash = Sha256Utils.digestStream(ByteArrayInputStream(data))
        val bytesHash = Sha256Utils.digestBytes(data)
        assertEquals(bytesHash, streamHash)
        assertEquals(64, streamHash.length)
    }

    @Test
    fun `mime categorization maps apk, archives, photos, and documents`() {
        assertEquals(FileCategory.APPS, MimeUtils.categorize("app.apk", "application/vnd.android.package-archive"))
        assertEquals(FileCategory.ARCHIVES, MimeUtils.categorize("bundle.zip", "application/zip"))
        assertEquals(FileCategory.PHOTOS, MimeUtils.categorize("pic.jpg", "image/jpeg"))
        assertEquals(FileCategory.DOCUMENTS, MimeUtils.categorize("sheet.xlsx", "application/octet-stream"))
    }

    @Test
    fun `formatters produce human readable sizes and ETAs`() {
        assertEquals("512 B", Formatters.formatBytes(512))
        assertEquals("1.5 KB", Formatters.formatBytes(1536))
        assertEquals("2m 5s", Formatters.formatEta(125))
    }
}
