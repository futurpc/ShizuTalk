package app.shizutalk.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.core.content.FileProvider
import app.shizutalk.BuildConfig
import app.shizutalk.R
import app.shizutalk.data.Settings
import app.shizutalk.work.ShownError
import app.shizutalk.work.shownText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object Updates {
    private const val LATEST = "https://api.github.com/repos/futurpc/ShizuTalk/releases/latest"
    private const val DAY = 24 * 3600_000L

    data class Section(val title: String, val items: List<String>)

    data class Release(
        val version: String,
        val notes: List<String>,
        val apkUrl: String,
        val apkBytes: Long,
        val changelog: List<Section> = emptyList(),
    )

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val fraction: Float?) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    fun newer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun notes(body: String): List<String> = changelog(body).flatMap { it.items }.take(4)

    fun changelog(body: String): List<Section> {
        val out = ArrayList<Section>()
        var title = ""
        var items = ArrayList<String>()
        fun close() {
            if (items.isNotEmpty() && !skipped(title)) out.add(Section(title, items))
            items = ArrayList()
        }
        for (raw in body.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("#") -> {
                    close()
                    title = line.trimStart('#').trim()
                }
                line.startsWith("- ") || line.startsWith("* ") -> {
                    val item = line.drop(2).replace("**", "").replace("`", "").trim()
                    if (item.isNotEmpty() && !technical(item)) items.add(item)
                }
            }
        }
        close()
        return out
    }

    private val HEX = Regex("""\b[0-9a-fA-F]{32,}\b""")
    private val FINGERPRINT = Regex("""([0-9A-Fa-f]{2}:){8,}[0-9A-Fa-f]{2}""")

    fun technical(item: String): Boolean {
        val t = item.lowercase()
        return HEX.containsMatchIn(item) || FINGERPRINT.containsMatchIn(item) ||
            t.contains("sha-256") || t.contains("sha256") || t.startsWith("signing certificate") || t.startsWith("verify")
    }

    private fun skipped(title: String): Boolean {
        val t = title.lowercase()
        return t.startsWith("install") || t.startsWith("verify")
    }

    fun offer(context: Context, release: Release) {
        val current = _state.value
        if (current is State.Downloading || current is State.Checking) return
        if (!newer(release.version, BuildConfig.VERSION_NAME)) return
        if (release.version == Settings.get(context).skippedVersion) return
        _state.value = State.Available(release)
    }

    fun latest(): Release? = fetch()

    fun dismiss(context: Context) {
        val current = _state.value
        if (current is State.Available) Settings.get(context).skippedVersion = current.release.version
        _state.value = State.Idle
    }

    suspend fun check(context: Context, manual: Boolean) {
        val settings = Settings.get(context)
        if (_state.value is State.Downloading || _state.value is State.Checking) return
        if (!manual && (!settings.autoUpdateCheck || System.currentTimeMillis() - settings.lastUpdateCheck < DAY)) return
        if (manual) _state.value = State.Checking
        val release = try {
            withContext(Dispatchers.IO) { fetch() }
        } catch (t: Throwable) {
            _state.value = if (manual) State.Failed(context.getString(R.string.update_check_failed, t.shownText(context))) else State.Idle
            return
        }
        settings.lastUpdateCheck = System.currentTimeMillis()
        _state.value = when {
            release != null && newer(release.version, BuildConfig.VERSION_NAME) && (manual || release.version != settings.skippedVersion) -> State.Available(release)
            manual -> State.UpToDate
            else -> State.Idle
        }
    }

    suspend fun install(context: Context, release: Release) {
        val pm = context.packageManager
        if (!pm.canRequestPackageInstalls()) {
            val intent = Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return
        }
        _state.value = State.Downloading(release, 0f)
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "ShizuTalk-${release.version}.apk")
        val error = try {
            withContext(Dispatchers.IO) {
                download(release, file) { f -> _state.value = State.Downloading(release, f) }
                verify(context, file)
            }
        } catch (t: Throwable) {
            context.getString(R.string.update_download_failed, t.shownText(context))
        }
        if (error != null) {
            file.delete()
            _state.value = State.Failed(error)
            return
        }
        _state.value = State.Available(release)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun installQuietly(context: Context, release: Release): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) return false
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "quiet-${release.version}.apk")
        try {
            download(release, file) {}
            verify(context, file)?.let { error(it) }
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            try {
                installer.openSession(id).use { session ->
                    session.openWrite("update.apk", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    if (!UpdateJob.idle(context)) {
                        session.abandon()
                        return false
                    }
                    val result = Intent(context, UpdateResultReceiver::class.java)
                    session.commit(
                        PendingIntent.getBroadcast(context, id, result, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender,
                    )
                }
            } catch (t: Throwable) {
                runCatching { installer.abandonSession(id) }
                throw t
            }
            return true
        } finally {
            file.delete()
        }
    }

    private fun fetch(): Release? {
        val connection = (URL(LATEST).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "ShizuTalk-Android")
        }
        try {
            if (connection.responseCode == 404) return null
            if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
            val json = Json.parseToJsonElement(connection.inputStream.bufferedReader().use { it.readText() }).jsonObject
            val tag = json["tag_name"]?.jsonPrimitive?.content ?: return null
            val apk = json["assets"]?.jsonArray?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true } ?: return null
            val body = json["body"]?.jsonPrimitive?.content.orEmpty()
            return Release(
                version = tag.removePrefix("v"),
                notes = notes(body),
                changelog = changelog(body),
                apkUrl = apk["browser_download_url"]?.jsonPrimitive?.content ?: return null,
                apkBytes = apk["size"]?.jsonPrimitive?.longOrNull ?: -1,
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun download(release: Release, file: File, onProgress: (Float?) -> Unit) {
        val connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ShizuTalk-Android")
        }
        try {
            if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkBytes
            var done = 0L
            var last = 0L
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (done - last > 256 * 1024) {
                            last = done
                            onProgress(if (total > 0) done.toFloat() / total else null)
                        }
                    }
                }
            }
            if (release.apkBytes > 0 && done != release.apkBytes) throw ShownError(R.string.error_download_incomplete)
        } finally {
            connection.disconnect()
        }
    }

    private fun verify(context: Context, file: File): String? {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: return context.getString(R.string.update_bad_file)
        val own = pm.getPackageInfo(context.packageName, flags)
        if (archive.packageName != context.packageName) return context.getString(R.string.update_bad_file)
        val theirs = archive.signingInfo?.apkContentsSigners.fingerprints()
        val ours = own.signingInfo?.apkContentsSigners.fingerprints()
        if (theirs.isEmpty() || theirs != ours) return context.getString(R.string.update_bad_file)
        if (archive.longVersionCode < own.longVersionCode) return context.getString(R.string.update_bad_file)
        return null
    }

    private fun Array<Signature>?.fingerprints(): Set<String> = this.orEmpty().map { s ->
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }.toSet()
}
