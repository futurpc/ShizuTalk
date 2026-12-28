package app.shizutalk.drive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.URL
import java.net.URLEncoder

interface TokenSource {
    fun token(): String
    fun refresh(stale: String): String
}

class DriveRest(private val tokens: TokenSource, private val stopped: () -> Boolean = { false }) : DriveClient {
    companion object {
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
        private const val SESSION = "https://www.googleapis.com/upload/"
        private const val FILE_FIELDS = "id,name,size,md5Checksum,appProperties,trashed"
        private const val MAX_READ = 8L * 1024 * 1024
        private val json = Json { ignoreUnknownKeys = true }
        private val RATE = setOf("userRateLimitExceeded", "rateLimitExceeded", "sharingRateLimitExceeded", "backendError", "dailyLimitExceeded", "quotaExceeded")
        private val LOST = setOf("appNotAuthorizedToFile", "insufficientFilePermissions", "notFound")

        fun errorOf(code: Int, body: String): DriveError {
            val error = runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonObject }.getOrNull()
            val reason = runCatching { error?.get("errors")?.jsonArray?.firstOrNull()?.jsonObject?.get("reason")?.jsonPrimitive?.contentOrNull }.getOrNull()
            val message = runCatching { error?.get("message")?.jsonPrimitive?.contentOrNull }.getOrNull() ?: "HTTP $code"
            val kind = when {
                code == 401 -> DriveError.Kind.AUTH
                code == 403 && reason == "insufficientPermissions" -> DriveError.Kind.AUTH
                code == 403 && reason == "storageQuotaExceeded" -> DriveError.Kind.FULL
                code == 403 && reason in RATE -> DriveError.Kind.TRANSIENT
                code == 404 || (code == 403 && reason in LOST) -> DriveError.Kind.NOT_FOUND
                code == 408 || code == 429 || code >= 500 -> DriveError.Kind.TRANSIENT
                else -> DriveError.Kind.OTHER
            }
            return DriveError(kind, message, code)
        }

        fun remote(o: JsonObject): RemoteFile = RemoteFile(
            id = o["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            size = o["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
            md5 = o["md5Checksum"]?.jsonPrimitive?.contentOrNull,
            props = o["appProperties"]?.let { p -> runCatching { p.jsonObject.mapValues { it.value.jsonPrimitive.content } }.getOrNull() }.orEmpty(),
            trashed = o["trashed"]?.jsonPrimitive?.contentOrNull == "true",
        )

        fun sessionUrl(location: String?): String = when {
            location == null -> throw DriveError(DriveError.Kind.TRANSIENT, "no upload session")
            !location.startsWith(SESSION) -> throw DriveError(DriveError.Kind.OTHER, "unexpected upload session")
            else -> location
        }

        private fun q(text: String): String = URLEncoder.encode(text, "UTF-8")
    }

    private fun <T> authed(block: (String) -> T): T {
        val token = tokens.token()
        return try {
            block(token)
        } catch (e: DriveError) {
            if (e.kind != DriveError.Kind.AUTH || e.code == 403) throw e
            block(tokens.refresh(token))
        }
    }

    private fun open(url: String, method: String, token: String?): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.useCaches = false
        if (method == "PATCH") {
            try {
                c.requestMethod = "PATCH"
            } catch (e: ProtocolException) {
                c.requestMethod = "POST"
                c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            }
        } else {
            c.requestMethod = method
        }
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        return c
    }

    private fun fail(c: HttpURLConnection, code: Int): Nothing {
        val body = runCatching { c.errorStream?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
        c.disconnect()
        throw errorOf(code, body)
    }

    private fun ok(c: HttpURLConnection): Int {
        val code = c.responseCode
        if (code !in 200..299) fail(c, code)
        return code
    }

    private fun bodyOf(c: HttpURLConnection): JsonObject = try {
        json.parseToJsonElement(c.inputStream.use { it.readBytes().decodeToString() }).jsonObject
    } finally {
        c.disconnect()
    }

    private fun get(url: String): JsonObject = authed { token ->
        val c = open(url, "GET", token)
        ok(c)
        bodyOf(c)
    }

    private fun sendJson(url: String, method: String, body: JsonObject): JsonObject = authed { token ->
        val c = open(url, method, token)
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        val bytes = body.toString().encodeToByteArray()
        c.setFixedLengthStreamingMode(bytes.size)
        c.outputStream.use { it.write(bytes) }
        ok(c)
        bodyOf(c)
    }

    override fun user(): String? =
        get("$API/about?fields=${q("user(emailAddress)")}")["user"]?.jsonObject?.get("emailAddress")?.jsonPrimitive?.contentOrNull

    override fun findFolder(): RemoteFile? {
        val query = "mimeType='${DriveNames.FOLDER_MIME}' and trashed=false and " +
            "appProperties has { key='${DriveNames.PROP_APP}' and value='${DriveNames.ROOT}' }"
        val o = get("$API/files?q=${q(query)}&orderBy=createdTime&pageSize=10&spaces=drive&fields=${q("files($FILE_FIELDS)")}")
        return o["files"]?.jsonArray?.map { remote(it.jsonObject) }?.firstOrNull { it.id.isNotEmpty() }
    }

    override fun createFolder(): RemoteFile = remote(
        sendJson(
            "$API/files?fields=${q(FILE_FIELDS)}", "POST",
            buildJsonObject {
                put("name", DriveNames.FOLDER)
                put("mimeType", DriveNames.FOLDER_MIME)
                putJsonObject("appProperties") { DriveNames.folderProps.forEach { (k, v) -> put(k, v) } }
            },
        ),
    )

    override fun file(id: String): RemoteFile? = try {
        remote(get("$API/files/${q(id)}?fields=${q(FILE_FIELDS)}"))
    } catch (e: DriveError) {
        if (e.kind == DriveError.Kind.NOT_FOUND) null else throw e
    }

    override fun list(folderId: String): List<RemoteFile> {
        val out = ArrayList<RemoteFile>()
        val query = "'$folderId' in parents and trashed=false"
        var page: String? = null
        do {
            if (stopped()) throw Stopped()
            val url = "$API/files?q=${q(query)}&pageSize=1000&spaces=drive&fields=${q("nextPageToken,files($FILE_FIELDS)")}" +
                (page?.let { "&pageToken=${q(it)}" } ?: "")
            val o = get(url)
            o["files"]?.jsonArray?.forEach { out += remote(it.jsonObject) }
            page = o["nextPageToken"]?.jsonPrimitive?.contentOrNull
        } while (page != null)
        return out
    }

    private fun metadata(target: Upload): JsonObject = buildJsonObject {
        put("name", target.name)
        put("mimeType", target.mime)
        if (target.existingId == null) putJsonArray("parents") { add(JsonPrimitive(target.folderId)) }
        putJsonObject("appProperties") { target.props.forEach { (k, v) -> put(k, v) } }
    }

    private fun uploadUrl(target: Upload, type: String): Pair<String, String> =
        if (target.existingId == null) "$UPLOAD?uploadType=$type&fields=${q(FILE_FIELDS)}" to "POST"
        else "$UPLOAD/${q(target.existingId)}?uploadType=$type&fields=${q(FILE_FIELDS)}" to "PATCH"

    override fun upload(target: Upload, source: File, progress: (Long) -> Unit): RemoteFile {
        val total = source.length()
        val session = authed { token ->
            val (url, method) = uploadUrl(target, "resumable")
            val c = open(url, method, token)
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            c.setRequestProperty("X-Upload-Content-Type", target.mime)
            c.setRequestProperty("X-Upload-Content-Length", total.toString())
            val bytes = metadata(target).toString().encodeToByteArray()
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            ok(c)
            val location = c.getHeaderField("Location")
            c.disconnect()
            sessionUrl(location)
        }
        var offset = 0L
        var attempts = 0
        var refreshed = false
        while (true) {
            if (stopped()) throw Stopped()
            try {
                return send(session, source, offset, total, progress)
            } catch (e: DriveError) {
                if (e.kind != DriveError.Kind.AUTH || e.code != 401 || refreshed) throw e
                refreshed = true
                tokens.refresh(tokens.token())
                val done = status(session, total) ?: throw DriveError(DriveError.Kind.TRANSIENT, "upload interrupted")
                if (done.second != null) return done.second!!
                offset = done.first
            } catch (e: Stopped) {
                throw e
            } catch (e: IOException) {
                if (++attempts > 3) throw DriveError(DriveError.Kind.TRANSIENT, e.message ?: "upload interrupted", cause = e)
                val done = status(session, total) ?: throw DriveError(DriveError.Kind.TRANSIENT, "upload interrupted")
                if (done.second != null) return done.second!!
                offset = done.first
            }
        }
    }

    private fun send(session: String, source: File, offset: Long, total: Long, progress: (Long) -> Unit): RemoteFile {
        val c = open(session, "PUT", tokens.token())
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/octet-stream")
            if (offset > 0) c.setRequestProperty("Content-Range", "bytes $offset-${total - 1}/$total")
            c.setFixedLengthStreamingMode(total - offset)
            RandomAccessFile(source, "r").use { raf ->
                raf.seek(offset)
                val buf = ByteArray(64 * 1024)
                var sent = offset
                c.outputStream.use { out ->
                    while (sent < total) {
                        if (stopped()) throw Stopped()
                        val n = raf.read(buf, 0, minOf(buf.size.toLong(), total - sent).toInt())
                        if (n < 0) break
                        out.write(buf, 0, n)
                        sent += n
                        progress(sent)
                    }
                }
            }
            val code = c.responseCode
            if (code == 200 || code == 201) return remote(bodyOf(c))
            if (code == 308) throw IOException("incomplete upload")
            fail(c, code)
        } catch (e: Throwable) {
            c.disconnect()
            throw e
        }
    }

    private fun status(session: String, total: Long): Pair<Long, RemoteFile?>? = runCatching {
        val c = open(session, "PUT", tokens.token())
        c.doOutput = true
        c.setRequestProperty("Content-Range", "bytes */$total")
        c.setFixedLengthStreamingMode(0)
        c.outputStream.close()
        when (val code = c.responseCode) {
            200, 201 -> 0L to remote(bodyOf(c))
            308 -> {
                val range = c.getHeaderField("Range")
                c.disconnect()
                (range?.substringAfter('-')?.toLongOrNull()?.plus(1) ?: 0L) to null
            }
            else -> {
                c.disconnect()
                if (code == 404 || code == 410) null else throw IOException("HTTP $code")
            }
        }
    }.getOrNull()

    override fun put(target: Upload, bytes: ByteArray): RemoteFile = authed { token ->
        val boundary = "shizutalk" + System.nanoTime()
        val body = ByteArrayOutputStream().apply {
            write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".encodeToByteArray())
            write(metadata(target).toString().encodeToByteArray())
            write("\r\n--$boundary\r\nContent-Type: ${target.mime}\r\n\r\n".encodeToByteArray())
            write(bytes)
            write("\r\n--$boundary--\r\n".encodeToByteArray())
        }.toByteArray()
        val (url, method) = uploadUrl(target, "multipart")
        val c = open(url, method, token)
        c.doOutput = true
        c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        c.setFixedLengthStreamingMode(body.size)
        c.outputStream.use { it.write(body) }
        ok(c)
        remote(bodyOf(c))
    }

    private fun media(id: String, use: (InputStream) -> Unit) = authed { token ->
        val c = open("$API/files/${q(id)}?alt=media", "GET", token)
        c.readTimeout = 120_000
        ok(c)
        try {
            c.inputStream.use(use)
        } finally {
            c.disconnect()
        }
    }

    override fun download(id: String, to: File, progress: (Long) -> Unit) = media(id) { input ->
        to.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            var got = 0L
            while (true) {
                if (stopped()) throw Stopped()
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                got += n
                progress(got)
            }
        }
    }

    override fun read(id: String): ByteArray {
        var bytes = ByteArray(0)
        media(id) { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_READ) throw DriveError(DriveError.Kind.OTHER, "file too large")
            }
            bytes = out.toByteArray()
        }
        return bytes
    }
}
