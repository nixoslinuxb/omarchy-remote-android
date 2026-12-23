package org.omarchyremote

import android.content.Context
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.source
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/**
 * Clipboard offers received over direct phone-to-phone connections. They wait
 * here, like offers relayed through the computer, until the user accepts or
 * declines them.
 */
object P2pInbox {
    private val _offers = MutableStateFlow<List<PendingClipboard>>(emptyList())
    val offers: StateFlow<List<PendingClipboard>> = _offers.asStateFlow()
    val events = MutableSharedFlow<String>(extraBufferCapacity = 8)

    @Synchronized
    fun addOffer(from: String, fromName: String, text: String) {
        val clipped = text.take(512 * 1024)
        if (clipped.isBlank()) return
        val offer = PendingClipboard(
            id = "p2p-" + UUID.randomUUID().toString(),
            from = from,
            fromName = fromName,
            text = clipped,
            local = true,
        )
        _offers.value = (_offers.value + offer).takeLast(5)
    }

    @Synchronized
    fun take(id: String): PendingClipboard? {
        val current = _offers.value
        val found = current.firstOrNull { it.id == id } ?: return null
        _offers.value = current.filterNot { it.id == id }
        return found
    }

    @Synchronized
    fun decline(id: String) {
        _offers.value = _offers.value.filterNot { it.id == id }
    }

    @Synchronized
    fun clear() {
        _offers.value = emptyList()
    }

    fun emit(message: String) {
        events.tryEmit(message)
    }
}

/** Sends a clipboard or file directly to another phone's listener. */
object P2pClient {
    private val JSON = "application/json; charset=utf-8".toMediaType()

    private fun client(intro: P2pIntro, streaming: Boolean): OkHttpClient {
        val base = RemoteClient.pinnedClient(intro.fingerprint).newBuilder()
        return if (streaming) {
            base.readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(0, TimeUnit.MILLISECONDS)
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .build()
        } else {
            base.build()
        }
    }

    private fun baseUrl(intro: P2pIntro): String {
        val host = if (intro.host.contains(":")) "[${intro.host}]" else intro.host
        return "https://$host:${intro.port}"
    }

    fun sendClipboard(intro: P2pIntro, text: String) {
        val body = JSONObject().put("text", text).toString().toRequestBody(JSON)
        val request = Request.Builder()
            .url(baseUrl(intro) + "/p2p/clipboard")
            .header("X-P2P-Token", intro.token)
            .post(body)
            .build()
        client(intro, streaming = false).newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Direct send failed: HTTP ${response.code}")
            }
        }
    }

    fun sendFile(
        intro: P2pIntro,
        name: String,
        mime: String,
        length: Long,
        path: String,
        open: () -> InputStream,
    ) {
        val encodedName = URLEncoder.encode(name, "UTF-8")
        val encodedPath = if (path.isEmpty()) ""
        else "&path=" + URLEncoder.encode(path, "UTF-8")
        val media = runCatching { mime.toMediaType() }
            .getOrElse { "application/octet-stream".toMediaType() }
        val body = object : RequestBody() {
            override fun contentType() = media
            override fun contentLength() = length
            override fun writeTo(sink: okio.BufferedSink) {
                open().use { input -> sink.writeAll(input.source()) }
            }
        }
        val request = Request.Builder()
            .url(baseUrl(intro) + "/p2p/file?name=$encodedName$encodedPath")
            .header("X-P2P-Token", intro.token)
            .post(body)
            .build()
        client(intro, streaming = true).newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Direct send failed: HTTP ${response.code}")
            }
        }
    }
}

/** Bounds a stream to exactly [left] bytes so a body cannot overrun it. */
private class LimitedInputStream(
    private val inner: InputStream,
    private var left: Long,
) : InputStream() {
    override fun read(): Int {
        if (left <= 0) return -1
        val value = inner.read()
        if (value >= 0) left--
        return value
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (left <= 0) return -1
        val want = minOf(length.toLong(), left).toInt()
        val read = inner.read(buffer, offset, want)
        if (read > 0) left -= read
        return read
    }
}

/**
 * A tiny TLS listener on this phone so another paired phone can hand it files
 * and clipboard offers without the computer carrying the bytes.
 *
 * The certificate is issued by the computer (which the phone already trusts to
 * pair) and its fingerprint is what senders pin from the computer's
 * introduction. Every request is checked against a short-lived token the
 * computer issued for this recipient; the listener asks the computer to verify
 * it with this phone's own paired token.
 */
class P2pServer(
    private val context: Context,
    private val verify: (String) -> P2pIdentity?,
) {
    companion object {
        private const val TAG = "P2pServer"
        private const val MAX_HEADER_BYTES = 32 * 1024
        private const val MAX_JSON_BODY = 1024 * 1024
        private const val MAX_FILE_BYTES = 2L * 1024 * 1024 * 1024
        private const val MAX_FS_CHUNK = 16 * 1024 * 1024
        private const val MAX_FS_PUT = 8L * 1024 * 1024 * 1024
        private const val VERIFY_CACHE_MS = 120_000L
    }

    private val slots = Semaphore(4)
    @Volatile
    private var running = false
    private var serverSocket: SSLServerSocket? = null
    private val verified = ConcurrentHashMap<String, Pair<P2pIdentity, Long>>()

    fun start(credentials: P2pCredentials): Int {
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(credentials.certPem.byteInputStream()) as X509Certificate
        val der = Base64.decode(
            credentials.keyPem.lines().filterNot { it.startsWith("-----") }.joinToString(""),
            Base64.DEFAULT,
        )
        val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(der))
        val password = "omarchy-p2p".toCharArray()
        val store = KeyStore.getInstance("PKCS12")
        store.load(null, null)
        store.setKeyEntry("p2p", key, password, arrayOf(cert))
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(store, password)
        val ssl = SSLContext.getInstance("TLS")
        ssl.init(kmf.keyManagers, null, null)
        val socket = ssl.serverSocketFactory.createServerSocket(0, 8) as SSLServerSocket
        serverSocket = socket
        running = true
        Thread({ acceptLoop(socket) }, "omarchy-p2p").apply {
            isDaemon = true
            start()
        }
        return socket.localPort
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun acceptLoop(socket: SSLServerSocket) {
        while (running) {
            val client = try {
                socket.accept() as SSLSocket
            } catch (error: Throwable) {
                break
            }
            if (!slots.tryAcquire()) {
                runCatching { client.close() }
                continue
            }
            Thread {
                try {
                    client.soTimeout = 15_000
                    handle(client)
                } catch (error: Throwable) {
                    Log.w(TAG, "p2p request failed: ${error.message}")
                } finally {
                    runCatching { client.close() }
                    slots.release()
                }
            }.apply { isDaemon = true }.start()
        }
    }

    private fun handle(client: SSLSocket) {
        val input = BufferedInputStream(client.inputStream, 65536)
        val output = BufferedOutputStream(client.outputStream)
        val requestLine = readLine(input) ?: return
        val pieces = requestLine.split(" ")
        if (pieces.size < 2) return sendJson(output, 400, JSONObject().put("error", "bad request"))
        val method = pieces[0].uppercase()
        val target = pieces[1]
        val headers = HashMap<String, String>()
        var headerBytes = 0
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            headerBytes += line.length
            if (headerBytes > MAX_HEADER_BYTES) return sendJson(output, 431, JSONObject().put("error", "headers too large"))
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val route = target.substringBefore('?')
        if (method == "GET" && route == "/p2p/ping") {
            return sendJson(output, 200, JSONObject().put("ok", true)
                .put("name", PairingStore.deviceName(context)))
        }
        val identity = identityFor(headers["x-p2p-token"].orEmpty())
            ?: return sendJson(output, 403, JSONObject().put("error", "invalid token"))
        // The file browser (read and write) is only for the paired computer
        // that holds the host browse token; a phone-to-phone token keeps to
        // the clipboard and Downloads/OmarchyRemote delivery endpoints.
        if (route.startsWith("/p2p/fs/") && identity.from != "local") {
            return sendJson(output, 403, JSONObject().put("error", "host only"))
        }
        if (route.startsWith("/p2p/fs/") && !PhoneFiles.hasAccess()) {
            TransferNotifier.filesAsked(context, identity.fromName.ifBlank { "The computer" })
            return sendJson(output, 403, JSONObject().put("error", "permission"))
        }
        when {
            method == "POST" && route == "/p2p/clipboard" -> handleClipboard(input, output, headers, identity)
            method == "POST" && route == "/p2p/file" -> handleFile(input, output, target, headers, identity)
            method == "GET" && route == "/p2p/fs/list" -> handleFsList(output, target, identity)
            method == "GET" && route == "/p2p/fs/get" -> handleFsGet(output, target, headers, identity)
            method == "POST" && route == "/p2p/fs/put" -> handleFsPut(input, output, target, headers)
            method == "POST" && route == "/p2p/fs/write" -> handleFsWrite(input, output, target, headers)
            method == "POST" && route == "/p2p/fs/mkdir" -> handleFsMkdir(output, target)
            method == "POST" && route == "/p2p/fs/truncate" -> handleFsTruncate(output, target)
            method == "POST" && route == "/p2p/fs/rename" -> handleFsRename(output, target)
            method == "POST" && route == "/p2p/fs/delete" -> handleFsDelete(output, target)
            else -> sendJson(output, 404, JSONObject().put("error", "not found"))
        }
    }

    private fun identityFor(token: String): P2pIdentity? {
        if (token.isEmpty()) return null
        val now = System.currentTimeMillis()
        verified[token]?.let { (identity, at) ->
            if (now - at < VERIFY_CACHE_MS) return identity
        }
        val identity = runCatching { verify(token) }.getOrNull() ?: return null
        if (verified.size > 64) verified.clear()
        verified[token] = identity to now
        return identity
    }

    private fun handleClipboard(
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
        identity: P2pIdentity,
    ) {
        val length = headers["content-length"]?.toLongOrNull() ?: -1L
        if (length < 0 || length > MAX_JSON_BODY) {
            return sendJson(output, 413, JSONObject().put("error", "body too large"))
        }
        val bytes = readExactly(input, length.toInt())
            ?: return sendJson(output, 400, JSONObject().put("error", "truncated"))
        val text = runCatching { JSONObject(String(bytes, Charsets.UTF_8)).optString("text", "") }
            .getOrDefault("")
        if (text.isBlank()) return sendJson(output, 400, JSONObject().put("error", "empty clipboard"))
        P2pInbox.addOffer(identity.from, identity.fromName, text)
        P2pInbox.emit("Clipboard from ${identity.fromName}")
        sendJson(output, 200, JSONObject().put("ok", true))
    }

    private fun handleFile(
        input: InputStream,
        output: OutputStream,
        target: String,
        headers: Map<String, String>,
        identity: P2pIdentity,
    ) {
        val length = headers["content-length"]?.toLongOrNull() ?: -1L
        if (length <= 0) return sendJson(output, 411, JSONObject().put("error", "length required"))
        if (length > MAX_FILE_BYTES) {
            return sendJson(output, 413, JSONObject().put("error", "file too large"))
        }
        val name = sanitizeName(queryParam(target, "name"))
        if (name.isEmpty()) return sendJson(output, 400, JSONObject().put("error", "bad name"))
        val folder = queryParam(target, "path").trim('/')
        val relative = if (folder.isEmpty()) name else "$folder/$name"
        try {
            val parts = DownloadsSaver.safeParts(relative)
            val saved = DownloadsSaver.save(
                context,
                parts.joinToString("/"),
                LimitedInputStream(input, length),
                DownloadsSaver.mimeFor(name),
            )
            TransferNotifier.received(context, saved)
            P2pInbox.emit("Received $saved from ${identity.fromName}")
            sendJson(output, 200, JSONObject().put("ok", true).put("name", saved))
        } catch (error: Throwable) {
            Log.w(TAG, "direct file failed: ${error.message}")
            sendJson(output, 500, JSONObject().put("error", "cannot save file"))
        }
    }

    /**
     * The computer browsing this phone's storage. Needs the user's all-files
     * access grant; without it the reply names the missing permission and a
     * notification points the user to the app, where the prompt lives.
     */
    private fun requireFileAccess(output: OutputStream, identity: P2pIdentity): Boolean {
        if (PhoneFiles.hasAccess()) return true
        TransferNotifier.filesAsked(context, identity.fromName.ifBlank { "The computer" })
        sendJson(output, 403, JSONObject().put("error", "permission"))
        return false
    }


    private fun handleFsList(output: OutputStream, target: String, identity: P2pIdentity) {
        if (!requireFileAccess(output, identity)) return
        val path = queryParam(target, "path")
        val result = runCatching { PhoneFiles.list(path) }.getOrElse {
            JSONObject().put("error", "cannot read directory")
        }
        if (result.has("error")) {
            sendJson(output, 400, result)
            return
        }
        sendJson(output, 200, result)
    }

    private fun handleFsGet(output: OutputStream, target: String, headers: Map<String, String>, identity: P2pIdentity) {
        if (!requireFileAccess(output, identity)) return
        val path = queryParam(target, "path")
        val file = PhoneFiles.resolve(path)
        if (file == null || !file.isFile || !file.canRead()) {
            // Folders, missing files, symlinks out of storage and traversal
            // attempts all look the same to the caller.
            sendJson(output, 404, JSONObject().put("error", "not found"))
            return
        }
        val length = file.length()
        // A download that was interrupted resumes with Range: bytes=<offset>-.
        var start = 0L
        var partial = false
        val rangeHeader = headers["range"]?.trim().orEmpty()
        if (rangeHeader.lowercase().startsWith("bytes=")) {
            val spec = rangeHeader.substring(6).substringBefore(',').trim()
            if (spec.endsWith("-")) {
                val offset = spec.dropLast(1).trim().toLongOrNull()
                if (offset == null) return sendJson(output, 416, JSONObject().put("error", "bad range"))
                if (offset > 0) {
                    start = offset
                    partial = true
                }
            }
        }
        if (start >= length && length > 0) {
            return sendJson(output, 416, JSONObject().put("error", "range not satisfiable")
                .put("size", length))
        }
        val remaining = length - start
        val head = if (partial) {
            "HTTP/1.1 206 Partial Content\r\n" +
                "Content-Type: application/octet-stream\r\n" +
                "Content-Range: bytes $start-${length - 1}/$length\r\n" +
                "Content-Length: $remaining\r\n" +
                "Accept-Ranges: bytes\r\n" +
                "Connection: close\r\n\r\n"
        } else {
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: application/octet-stream\r\n" +
                "Content-Length: $length\r\n" +
                "Accept-Ranges: bytes\r\n" +
                "Connection: close\r\n\r\n"
        }
        try {
            output.write(head.toByteArray(Charsets.ISO_8859_1))
            file.inputStream().use { stream ->
                if (start > 0) {
                    var skipped = 0L
                    while (skipped < start) {
                        val step = stream.skip(start - skipped)
                        if (step <= 0) break
                        skipped += step
                    }
                    if (skipped < start) return
                }
                val buffer = ByteArray(65536)
                var sent = 0L
                while (sent < remaining) {
                    val want = minOf(buffer.size.toLong(), remaining - sent).toInt()
                    val read = stream.read(buffer, 0, want)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    sent += read
                }
                output.flush()
            }
        } catch (error: Throwable) {
            Log.w(TAG, "fs get failed: ${error.message}")
        }
    }

    private fun fsReply(output: OutputStream, result: JSONObject) {
        if (result.has("error")) {
            val code = when {
                result.optString("error") == "not found" -> 404
                result.optString("error") == "denied" -> 403
                else -> 400
            }
            sendJson(output, code, result)
        } else {
            sendJson(output, 200, result)
        }
    }

    private fun handleFsPut(
        input: InputStream,
        output: OutputStream,
        target: String,
        headers: Map<String, String>,
    ) {
        val length = headers["content-length"]?.toLongOrNull() ?: -1L
        if (length < 0) return sendJson(output, 411, JSONObject().put("error", "length required"))
        if (length > MAX_FS_PUT) return sendJson(output, 413, JSONObject().put("error", "file too large"))
        val path = queryParam(target, "path")
        val result = PhoneFiles.putStream(path, LimitedInputStream(input, length), length)
        fsReply(output, result)
    }

    private fun handleFsWrite(
        input: InputStream,
        output: OutputStream,
        target: String,
        headers: Map<String, String>,
    ) {
        val length = headers["content-length"]?.toLongOrNull() ?: -1L
        if (length < 0 || length > MAX_FS_CHUNK) {
            return sendJson(output, 413, JSONObject().put("error", "chunk too large"))
        }
        val offset = queryParam(target, "offset").toLongOrNull() ?: 0L
        val truncate = queryParam(target, "truncate") == "1"
        val bytes = readExactly(input, length.toInt())
            ?: return sendJson(output, 400, JSONObject().put("error", "truncated"))
        val result = PhoneFiles.writeAt(queryParam(target, "path"), offset, bytes, bytes.size, truncate)
        fsReply(output, result)
    }

    private fun handleFsMkdir(output: OutputStream, target: String) {
        fsReply(output, PhoneFiles.create(queryParam(target, "path"), dir = true))
    }

    private fun handleFsTruncate(output: OutputStream, target: String) {
        val size = queryParam(target, "size").toLongOrNull() ?: -1L
        fsReply(output, PhoneFiles.truncate(queryParam(target, "path"), size))
    }

    private fun handleFsRename(output: OutputStream, target: String) {
        fsReply(output, PhoneFiles.rename(queryParam(target, "from"), queryParam(target, "to")))
    }

    private fun handleFsDelete(output: OutputStream, target: String) {
        val dir = queryParam(target, "dir") == "1"
        fsReply(output, PhoneFiles.delete(queryParam(target, "path"), dir))
    }

    private fun sanitizeName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base.filter { it.isPrintable() && it != '/' && it != '\\' && it != '\u0000' }
            .trimStart('.')
        return cleaned.take(120)
    }

    private fun Char.isPrintable(): Boolean = this >= ' ' && this != '\u007f'

    private fun queryParam(target: String, key: String): String {
        val query = target.substringAfter('?', "")
        for (part in query.split('&')) {
            if (part.isEmpty()) continue
            val index = part.indexOf('=')
            val name = if (index >= 0) part.substring(0, index) else part
            if (name == key) {
                val value = if (index >= 0) part.substring(index + 1) else ""
                return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault("")
            }
        }
        return ""
    }

    private fun readLine(input: InputStream, limit: Int = 8192): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            if (value == -1) {
                return if (buffer.size() == 0) null else buffer.toString("ISO-8859-1")
            }
            if (value == '\n'.code) break
            if (value != '\r'.code) buffer.write(value)
            if (buffer.size() > limit) throw IllegalStateException("line too long")
        }
        return buffer.toString("ISO-8859-1")
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray? {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read <= 0) return null
            offset += read
        }
        return out
    }

    private fun sendJson(output: OutputStream, code: Int, payload: JSONObject) {
        val body = payload.toString().toByteArray(Charsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            411 -> "Length Required"
            413 -> "Payload Too Large"
            431 -> "Request Header Fields Too Large"
            else -> "Error"
        }
        val head = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: application/json\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        runCatching {
            output.write(head.toByteArray(Charsets.ISO_8859_1))
            output.write(body)
            output.flush()
        }
    }
}
