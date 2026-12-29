package app.cwp.localshare.core.network

import android.net.Uri
import app.cwp.localshare.core.common.di.ApplicationScope
import app.cwp.localshare.core.common.di.IoDispatcher
import app.cwp.localshare.core.common.model.FileItem
import app.cwp.localshare.core.common.util.FilenameSanitizer
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.common.util.MimeUtils
import app.cwp.localshare.core.common.util.Sha256Utils
import app.cwp.localshare.core.files.FileRepository
import app.cwp.localshare.core.security.LocalTlsManager
import app.cwp.localshare.core.security.RateLimiter
import app.cwp.localshare.core.security.SessionTokenManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLServerSocket

data class WebSharingActivityLog(
    val id: String,
    val message: String,
    val bytes: Long,
    val timestamp: Long = System.currentTimeMillis()
)

data class WebSharingState(
    val isRunning: Boolean = false,
    val isHttps: Boolean = false,
    val serverUrl: String? = null,
    val accessToken: String = "",
    val expiresAt: Long = 0L,
    val sharedFiles: List<FileItem> = emptyList(),
    val activeSessionsCount: Int = 0,
    val activityLogs: List<WebSharingActivityLog> = emptyList(),
    val lastError: String? = null
)

/**
 * Embedded local-only HTTP/HTTPS sharing server for browser-based file exchange.
 * Requires explicit user start/stop, ephemeral access token, filename sanitization,
 * upload size limits, rate limiting, and session expiration.
 */
@Singleton
class WebSharingServer @Inject constructor(
    private val fileRepository: FileRepository,
    private val tlsManager: LocalTlsManager,
    private val tokenManager: SessionTokenManager,
    private val rateLimiter: RateLimiter,
    private val diagnosticsRepository: NetworkDiagnosticsRepository,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val appScope: CoroutineScope
) {
    private val _state = MutableStateFlow(WebSharingState())
    val state: StateFlow<WebSharingState> = _state.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var expiryJob: Job? = null

    private val maxUploadBytes = 2L * 1024L * 1024L * 1024L // 2 GB safety cap per upload

    @Synchronized
    fun startServer(
        port: Int = 8765,
        useHttps: Boolean = false,
        ttlMinutes: Int = 15,
        initialSharedFiles: List<FileItem> = emptyList()
    ): Result<String> = runCatching {
        stopServer()
        val hostIp = diagnosticsRepository.getPreferredLocalIp()
            ?: throw IllegalStateException("Connect to Wi-Fi or enable hotspot before starting Web Sharing")

        val tokenObj = tokenManager.createToken(ttlMinutes = ttlMinutes, singleUse = false)
        val socket: ServerSocket = if (useHttps) {
            val ctx = tlsManager.createServerSslContext()
            val ss = ctx.serverSocketFactory.createServerSocket(port, 32, InetAddress.getByName("0.0.0.0")) as SSLServerSocket
            tlsManager.configureServerSocket(ss)
            ss
        } else {
            ServerSocket(port, 32, InetAddress.getByName("0.0.0.0"))
        }
        serverSocket = socket

        val scheme = if (useHttps) "https" else "http"
        val url = "$scheme://$hostIp:$port/?token=${tokenObj.token}"

        _state.value = WebSharingState(
            isRunning = true,
            isHttps = useHttps,
            serverUrl = url,
            accessToken = tokenObj.token,
            expiresAt = tokenObj.expiresAt,
            sharedFiles = initialSharedFiles,
            activityLogs = listOf(
                WebSharingActivityLog(UUID.randomUUID().toString(), "Server started at $scheme://$hostIp:$port", 0L)
            )
        )

        acceptJob = appScope.launch(ioDispatcher) {
            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch(ioDispatcher) { handleClient(client, tokenObj.token) }
            }
        }

        expiryJob = appScope.launch(ioDispatcher) {
            val waitMs = (tokenObj.expiresAt - System.currentTimeMillis()).coerceAtLeast(1000L)
            delay(waitMs)
            stopServer()
        }

        url
    }.onFailure { err ->
        _state.update { it.copy(isRunning = false, lastError = err.message) }
    }

    fun updateSharedFiles(files: List<FileItem>) {
        _state.update { it.copy(sharedFiles = files) }
    }

    @Synchronized
    fun stopServer() {
        acceptJob?.cancel()
        acceptJob = null
        expiryJob?.cancel()
        expiryJob = null
        val currentToken = _state.value.accessToken
        if (currentToken.isNotBlank()) tokenManager.revokeToken(currentToken)
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.update {
            it.copy(
                isRunning = false,
                serverUrl = null,
                accessToken = "",
                activeSessionsCount = 0
            )
        }
    }

    private suspend fun handleClient(socket: Socket, expectedToken: String) {
        socket.soTimeout = 30_000
        val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
        if (!rateLimiter.allowRequest("web:$remoteIp", maxRequests = 120, windowMs = 60_000L)) {
            runCatching {
                socket.getOutputStream().write("HTTP/1.1 429 Too Many Requests\r\nConnection: close\r\n\r\nRate limit exceeded".toByteArray())
            }
            runCatching { socket.close() }
            return
        }

        _state.update { it.copy(activeSessionsCount = it.activeSessionsCount + 1) }
        try {
            val rawIn = BufferedInputStream(socket.getInputStream(), 65536)
            val rawOut = BufferedOutputStream(socket.getOutputStream(), 65536)
            val requestLine = readLineCrlf(rawIn) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val pathOnly = fullTarget.substringBefore('?')
            val queryParams = parseQuery(fullTarget.substringAfter('?', ""))

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLineCrlf(rawIn) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val token = queryParams["token"] ?: headers["x-localshare-token"]
            if (System.currentTimeMillis() > _state.value.expiresAt || !tokenManager.constantTimeEquals(expectedToken, token ?: "")) {
                sendTextResponse(rawOut, 401, "Unauthorized", "Invalid or expired LocalShare access token.")
                return
            }

            when {
                method == "GET" && pathOnly == "/" -> {
                    val html = buildPortalHtml(expectedToken, _state.value.sharedFiles)
                    sendHtmlResponse(rawOut, html)
                }
                method == "GET" && pathOnly == "/api/files" -> {
                    val jsonBody = json.encodeToString(_state.value.sharedFiles.map {
                        mapOf("id" to it.id, "name" to it.name, "size" to it.sizeBytes.toString())
                    })
                    sendJsonResponse(rawOut, jsonBody)
                }
                method == "GET" && pathOnly == "/download" -> {
                    val fileId = queryParams["id"]
                    val item = _state.value.sharedFiles.firstOrNull { it.id == fileId }
                    if (item == null) {
                        sendTextResponse(rawOut, 404, "Not Found", "File not available in this session.")
                    } else {
                        sendFileDownload(rawOut, item)
                        appendLog("Browser downloaded ${item.name}", item.sizeBytes)
                    }
                }
                method == "POST" && pathOnly == "/upload" -> {
                    val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                    if (contentLength <= 0 || contentLength > maxUploadBytes) {
                        sendTextResponse(rawOut, 413, "Payload Too Large", "Upload size invalid or exceeds 2 GB cap.")
                        return
                    }
                    val rawName = queryParams["name"] ?: headers["x-file-name"] ?: "browser_upload"
                    val decodedName = runCatching { URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
                    val safeName = FilenameSanitizer.sanitizeFilename(decodedName, "upload.bin")
                    val tempFile = File(fileRepository.getTempDirectory(), "${UUID.randomUUID()}_$safeName")
                    var received = 0L
                    FileOutputStream(tempFile).use { fos ->
                        val buf = ByteArray(65536)
                        var remaining = contentLength
                        while (remaining > 0) {
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val n = rawIn.read(buf, 0, toRead)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                            remaining -= n
                            received += n
                        }
                    }
                    if (received != contentLength) {
                        tempFile.delete()
                        sendTextResponse(rawOut, 400, "Bad Request", "Incomplete upload stream.")
                        return
                    }
                    val mime = MimeUtils.guessMimeType(safeName)
                    val destUri = fileRepository.commitVerifiedReceivedFile(
                        tempFile = tempFile,
                        relativePath = safeName,
                        mimeType = mime,
                        customTreeUri = null,
                        conflictPolicy = app.cwp.localshare.core.common.model.ConflictPolicy.RENAME,
                        autoOrganize = true
                    )
                    appendLog("Browser uploaded $safeName (${Formatters.formatBytes(received)})", received)
                    sendJsonResponse(rawOut, """{"status":"ok","savedUri":"$destUri"}""")
                }
                else -> sendTextResponse(rawOut, 404, "Not Found", "Unknown endpoint.")
            }
        } catch (_: Exception) {
        } finally {
            _state.update { it.copy(activeSessionsCount = (it.activeSessionsCount - 1).coerceAtLeast(0)) }
            runCatching { socket.close() }
        }
    }

    private fun appendLog(message: String, bytes: Long) {
        _state.update { current ->
            val updated = (listOf(WebSharingActivityLog(UUID.randomUUID().toString(), message, bytes)) + current.activityLogs).take(30)
            current.copy(activityLogs = updated)
        }
    }

    private fun sendFileDownload(out: OutputStream, item: FileItem) {
        val safeName = FilenameSanitizer.sanitizeFilename(item.name)
        val encodedName = URLEncoder.encode(safeName, "UTF-8").replace("+", "%20")
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: ${item.mimeType}\r\n")
            append("Content-Length: ${item.sizeBytes}\r\n")
            append("Content-Disposition: attachment; filename=\"$safeName\"; filename*=UTF-8''$encodedName\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        fileRepository.openInputStream(item.uriString).use { inp ->
            val buf = ByteArray(65536)
            while (true) {
                val r = inp.read(buf)
                if (r <= 0) break
                out.write(buf, 0, r)
            }
        }
        out.flush()
    }

    private fun sendHtmlResponse(out: OutputStream, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun sendJsonResponse(out: OutputStream, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun sendTextResponse(out: OutputStream, code: Int, reason: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code $reason\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun readLineCrlf(input: InputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString("UTF-8")
            }
            if (b == '\n'.code) {
                val str = baos.toString("UTF-8")
                return if (prev == '\r'.code && str.endsWith("\r")) str.dropLast(1) else str
            }
            baos.write(b)
            prev = b
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else pair.substring(0, idx) to runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
        }.toMap()
    }

    private fun buildPortalHtml(token: String, files: List<FileItem>): String {
        val fileRows = if (files.isEmpty()) {
            "<p class='muted'>No files queued for download yet. You can still upload files to the Android device below.</p>"
        } else {
            files.joinToString("") { item ->
                val encId = URLEncoder.encode(item.id, "UTF-8")
                val safeLabel = item.name.replace("<", "&lt;").replace(">", "&gt;")
                "<div class='file-row'><div><strong>$safeLabel</strong><div class='muted'>${Formatters.formatBytes(item.sizeBytes)}</div></div><a class='btn' href='/download?token=$token&id=$encId'>Download</a></div>"
            }
        }
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>LocalShare Web Portal — CWP</title>
              <style>
                body { font-family: system-ui, -apple-system, sans-serif; background:#070B19; color:#EEF4FF; margin:0; padding:24px; }
                .wrap { max-width:720px; margin:0 auto; }
                .card { background:rgba(255,255,255,0.06); border:1px solid rgba(0,229,255,0.22); border-radius:20px; padding:20px; margin-bottom:18px; backdrop-filter:blur(12px); }
                h1 { margin:0 0 6px; font-size:24px; background:linear-gradient(90deg,#448AFF,#00E5FF,#B388FF); -webkit-background-clip:text; color:transparent; }
                .muted { color:#9DB2CE; font-size:13px; }
                .file-row { display:flex; justify-content:space-between; align-items:center; padding:12px 0; border-bottom:1px solid rgba(255,255,255,0.08); }
                .btn { background:#2962FF; color:#fff; text-decoration:none; padding:9px 16px; border-radius:12px; font-weight:600; border:none; cursor:pointer; }
                .drop { border:2px dashed #00E5FF; border-radius:16px; padding:28px; text-align:center; margin-top:10px; }
                progress { width:100%; height:10px; margin-top:12px; display:none; }
              </style>
            </head>
            <body>
              <div class="wrap">
                <div class="card">
                  <h1>LocalShare Web Portal</h1>
                  <div class="muted">Offline LAN Session by CWP • Token Protected</div>
                </div>
                <div class="card">
                  <h3>Send Files to Phone</h3>
                  <div class="drop">
                    <input id="picker" type="file" multiple />
                    <br/><br/>
                    <button class="btn" onclick="uploadFiles()">Upload Selected Files</button>
                    <progress id="prog" max="100" value="0"></progress>
                    <div id="status" class="muted" style="margin-top:8px;"></div>
                  </div>
                </div>
                <div class="card">
                  <h3>Download From Phone</h3>
                  $fileRows
                </div>
              </div>
              <script>
                async function uploadFiles() {
                  const input = document.getElementById('picker');
                  const status = document.getElementById('status');
                  const prog = document.getElementById('prog');
                  if (!input.files.length) { status.textContent = 'Select at least one file first.'; return; }
                  prog.style.display = 'block';
                  for (let i = 0; i < input.files.length; i++) {
                    const f = input.files[i];
                    status.textContent = 'Uploading ' + f.name + '...';
                    await new Promise((resolve, reject) => {
                      const xhr = new XMLHttpRequest();
                      xhr.open('POST', '/upload?token=$token&name=' + encodeURIComponent(f.name));
                      xhr.upload.onprogress = (e) => { if (e.lengthComputable) prog.value = Math.round((e.loaded / e.total) * 100); };
                      xhr.onload = () => xhr.status < 300 ? resolve() : reject(new Error(xhr.responseText));
                      xhr.onerror = () => reject(new Error('Network error'));
                      xhr.send(f);
                    });
                  }
                  status.textContent = 'All selected files uploaded and verified!';
                }
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
