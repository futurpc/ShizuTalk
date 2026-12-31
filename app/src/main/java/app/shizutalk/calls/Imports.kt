package app.shizutalk.calls

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Direction
import app.shizutalk.data.FolderMoves
import app.shizutalk.data.Recordings
import app.shizutalk.data.Settings
import app.shizutalk.shell.AudioQuality
import app.shizutalk.shell.CaptureModes
import app.shizutalk.transcription.Speech
import app.shizutalk.work.CallService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object Imports {
    enum class Outcome { IMPORTED, DUPLICATE, UNSUPPORTED, TOO_LARGE }

    const val MAX_BYTES = 2L * 1024 * 1024 * 1024
    private const val EDGE = 64 * 1024

    data class Progress(
        val done: Int,
        val total: Int,
        val imported: Int,
        val duplicates: Int,
        val unsupported: Int,
        val finished: Boolean,
        val tooLarge: Int = 0,
    )

    data class Probe(val mime: String, val channels: Int, val durationMs: Long)

    val MIME_TYPES = arrayOf("audio/*")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress
    val running: Boolean get() = _progress.value?.finished == false

    private val OURS = Regex("""^(\d{4})-(\d{2})-(\d{2}) (\d{2})\.(\d{2}) (.+)$""")
    private val NUMBER = Regex("""\+?\d[\d().-]{5,}\d""")
    private val SPACED = Regex("""\+\d[\d ().-]{5,}\d""")

    fun start(context: Context, uris: List<Uri>): Boolean {
        if (running || uris.isEmpty()) return false
        val app = context.applicationContext
        _progress.value = Progress(0, uris.size, 0, 0, 0, finished = false)
        scope.launch {
            var imported = 0
            var duplicates = 0
            var unsupported = 0
            var tooLarge = 0
            uris.forEachIndexed { i, uri ->
                when (runCatching { one(app, uri) }.getOrDefault(Outcome.UNSUPPORTED)) {
                    Outcome.IMPORTED -> imported++
                    Outcome.DUPLICATE -> duplicates++
                    Outcome.UNSUPPORTED -> unsupported++
                    Outcome.TOO_LARGE -> tooLarge++
                }
                _progress.value = Progress(i + 1, uris.size, imported, duplicates, unsupported, finished = false, tooLarge = tooLarge)
            }
            _progress.value = Progress(uris.size, uris.size, imported, duplicates, unsupported, finished = true, tooLarge = tooLarge)
        }
        return true
    }

    fun dismiss() {
        if (_progress.value?.finished == true) _progress.value = null
    }

    fun number(base: String): String? = sequenceOf(NUMBER, SPACED).flatMap { r ->
        r.findAll(base).map { m -> m.value.filter { it.isDigit() || it == '+' } }
    }.firstOrNull { it.count(Char::isDigit) in 7..15 }

    fun ours(base: String, zone: TimeZone = TimeZone.getDefault()): Pair<Long, String>? {
        val m = OURS.matchEntire(base) ?: return null
        val (y, mo, d, h, mi, who) = m.destructured
        val cal = Calendar.getInstance(zone).apply {
            clear()
            set(y.toInt(), mo.toInt() - 1, d.toInt(), h.toInt(), mi.toInt(), 0)
        }
        return cal.timeInMillis to who.trim()
    }

    fun storedExtension(ext: String, mime: String): String? = when {
        ext == "mp3" && mime == "audio/mpeg" -> "mp3"
        (ext == "m4a" || ext == "mp4") && mime == "audio/mp4a-latm" -> "m4a"
        (ext == "ogg" || ext == "opus") && mime == "audio/opus" -> "ogg"
        else -> null
    }

    fun key(name: String, size: Long, modified: Long): String = "$name|$size|$modified"

    fun reliable(size: Long, modified: Long): Boolean = size >= 0 && modified > 0

    fun contentKey(name: String, file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val length = file.length()
        java.io.RandomAccessFile(file, "r").use { f ->
            val head = ByteArray(minOf(EDGE.toLong(), length).toInt())
            f.readFully(head)
            digest.update(head)
            if (length > EDGE) {
                val tailSize = minOf(EDGE.toLong(), length - EDGE).toInt()
                val tail = ByteArray(tailSize)
                f.seek(length - tailSize)
                f.readFully(tail)
                digest.update(tail)
            }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return "$name|$length|h:$hex"
    }

    private class TooLarge : Exception()

    fun millis(time: Long): Long = if (time in 1..99_999_999_999L) time * 1000 else time

    fun uniqueId(at: Long, taken: (String) -> Boolean): String {
        var t = at
        repeat(600) {
            val id = Recorder.newId(t) + "-i"
            if (!taken(id)) return id
            t += 1000
        }
        return Recorder.newId(at) + "-i" + System.nanoTime()
    }

    fun parseMetadataDate(value: String?, now: Long = System.currentTimeMillis()): Long? {
        if (value.isNullOrBlank()) return null
        val formats = listOf("yyyyMMdd'T'HHmmss.SSS'Z'", "yyyyMMdd'T'HHmmss'Z'", "yyyyMMdd'T'HHmmss")
        for (f in formats) {
            val parsed = runCatching {
                SimpleDateFormat(f, Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(value)?.time
            }.getOrNull()
            if (parsed != null && parsed in 946_684_800_000L..now) return parsed
        }
        return null
    }

    private data class Meta(val name: String, val size: Long, val modified: Long)

    private fun meta(context: Context, uri: Uri): Meta {
        var name: String? = null
        var size = -1L
        var modified = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { if (!c.isNull(it)) name = c.getString(it) }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { if (!c.isNull(it)) size = c.getLong(it) }
                    c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 }?.let { if (!c.isNull(it)) modified = c.getLong(it) }
                }
            }
        }
        return Meta(name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Recording", size, millis(modified))
    }

    fun probe(file: File): Probe? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.path)
            val format = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000 else 0L
            Probe(
                format.getString(MediaFormat.KEY_MIME)!!,
                if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1,
                duration,
            )
        } catch (t: Throwable) {
            null
        } finally {
            extractor.release()
        }
    }

    private fun recordedAt(file: File): Long? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            parseMetadataDate(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))
        } finally {
            r.release()
        }
    }.getOrNull()

    private fun copyCapped(input: java.io.InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(256 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_BYTES) throw TooLarge()
            output.write(buffer, 0, n)
        }
    }

    private fun one(context: Context, uri: Uri): Outcome {
        CallStore.init(context)
        val settings = Settings.get(context)
        val meta = meta(context, uri)
        if (meta.size > MAX_BYTES) return Outcome.TOO_LARGE
        val known = (CallStore.calls.value + CallStore.bin.value).mapNotNull { it.importKey }.toSet()
        var key = key(meta.name, meta.size, meta.modified)
        if (reliable(meta.size, meta.modified) && key in known) return Outcome.DUPLICATE
        val base = meta.name.substringBeforeLast('.')
        val ext = meta.name.substringAfterLast('.', "").lowercase()
        val dir = File(context.cacheDir, "import").apply { mkdirs() }
        val tmp = File(dir, "${System.nanoTime()}.${ext.ifEmpty { "audio" }}")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return Outcome.UNSUPPORTED
            try {
                input.use { i -> tmp.outputStream().use { o -> copyCapped(i, o) } }
            } catch (e: TooLarge) {
                return Outcome.TOO_LARGE
            }
            if (!reliable(meta.size, meta.modified)) {
                key = contentKey(meta.name, tmp)
                if (key in known) return Outcome.DUPLICATE
            }
            val probe = probe(tmp) ?: return Outcome.UNSUPPORTED
            val ours = ours(base)
            val date = ours?.first ?: recordedAt(tmp) ?: meta.modified.takeIf { it > 946_684_800_000L } ?: System.currentTimeMillis()
            val kept = storedExtension(ext, probe.mime)
            val finalExt = kept ?: AudioQuality.extension(settings.recordFormat)
            val id = uniqueId(date) { CallStore.get(it) != null || CallStore.newAudioFile(it, finalExt).exists() }
            val dst = CallStore.newAudioFile(id, finalExt)
            val stored = if (kept != null) {
                runCatching { tmp.copyTo(dst, overwrite = true) }.isSuccess
            } else {
                Encode.file(tmp, dst, settings.recordFormat, settings.recordQuality, expectedMs = probe.durationMs.takeIf { it > 0 }, slack = 0.05)
            }
            if (!stored) {
                dst.delete()
                return Outcome.UNSUPPORTED
            }
            val duration = AudioTrim.durationMs(dst)?.takeIf { it > 0 } ?: probe.durationMs
            val who = ours?.second ?: base
            val number = number(who)
            val contact = CallLogLookup.contactName(context, number)
            val channels = probe.channels.coerceAtMost(2)
            val record = CallRecord(
                id = id,
                startedAt = date,
                endedAt = date + duration,
                durationMs = duration,
                number = number,
                name = contact,
                customName = if (contact == null && number == null) who else null,
                direction = Direction.UNKNOWN,
                audioFile = dst.name,
                codec = AudioQuality.ofExtension(finalExt),
                captureMode = if (ours != null && channels == 2) CaptureModes.SPLIT else CaptureModes.MIXED,
                channels = channels,
                imported = true,
                importKey = key,
            )
            if (!CallStore.save(record)) {
                dst.delete()
                return Outcome.UNSUPPORTED
            }
            settings.storageFolder?.let { tree ->
                runCatching { FolderMoves.exclusive { CallStore.get(id)?.let { Recordings.toFolder(context, it, Uri.parse(tree)) } } }
            }
            if (settings.autoTranscribe && Speech.isInstalled(context, Speech.pack(context, record))) {
                runCatching { CallService.process(context, id, transcribe = true, summarize = settings.autoSummarize) }
            }
            return Outcome.IMPORTED
        } finally {
            tmp.delete()
        }
    }
}
