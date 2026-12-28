package app.shizutalk.drive

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import java.io.File

class FakeDrive : DriveClient {
    class Stored(val file: RemoteFile, val bytes: ByteArray)

    val files = LinkedHashMap<String, Stored>()
    var folder: RemoteFile? = null
    val failFor = mutableSetOf<String>()
    val failKinds = mutableSetOf<String>()
    val mimes = HashMap<String, String>()
    val reads = mutableListOf<String>()
    val corruptFor = mutableSetOf<String>()
    var authFails = false
    var fullAfter = Int.MAX_VALUE
    var uploads = 0
    var puts = 0
    val putKinds = mutableListOf<String?>()
    var chunk = 0
    var sentBytes = 0L
    var lists = 0
    private var next = 0

    override fun user(): String = "someone@example.com"

    override fun findFolder(): RemoteFile? = folder?.takeIf { !it.trashed }

    override fun createFolder(): RemoteFile = RemoteFile("folder${next++}", DriveNames.FOLDER, props = DriveNames.folderProps).also { folder = it }

    override fun file(id: String): RemoteFile? = if (id == folder?.id) folder else files[id]?.file

    override fun list(folderId: String): List<RemoteFile> {
        lists++
        if (authFails) throw DriveError(DriveError.Kind.AUTH, "expired", 401)
        return if (folderId == folder?.id) files.values.map { it.file }.filter { !it.trashed } else emptyList()
    }

    private fun store(target: Upload, bytes: ByteArray): RemoteFile {
        if (authFails) throw DriveError(DriveError.Kind.AUTH, "expired", 401)
        if (target.props[DriveNames.PROP_CALL] in failFor || target.props[DriveNames.PROP_KIND] in failKinds) throw DriveError(DriveError.Kind.TRANSIENT, "boom", 503)
        if (uploads + puts >= fullAfter) throw DriveError(DriveError.Kind.FULL, "full", 403)
        val id = when {
            target.existingId == null -> "file${next++}"
            target.existingId in files -> target.existingId
            else -> throw DriveError(DriveError.Kind.NOT_FOUND, "gone", 404)
        }
        val kept = if (target.props[DriveNames.PROP_CALL] in corruptFor && target.props[DriveNames.PROP_KIND] == DriveNames.AUDIO) {
            bytes.copyOf().also { if (it.isNotEmpty()) it[0] = (it[0] + 1).toByte() }
        } else bytes
        val file = RemoteFile(id, target.name, kept.size.toLong(), Sidecar.md5(kept), target.props)
        files[id] = Stored(file, kept)
        mimes[id] = target.mime
        return file
    }

    override fun upload(target: Upload, source: File, progress: (Long) -> Unit): RemoteFile {
        uploads++
        val bytes = source.readBytes()
        val step = if (chunk > 0) chunk.toLong() else bytes.size.toLong().coerceAtLeast(1L)
        var sent = 0L
        do {
            sent = minOf(bytes.size.toLong(), sent + step)
            sentBytes = sent
            progress(sent)
        } while (sent < bytes.size)
        return store(target, bytes)
    }

    override fun put(target: Upload, bytes: ByteArray): RemoteFile {
        puts++
        putKinds += target.props[DriveNames.PROP_KIND]
        return store(target, bytes)
    }

    fun puts(kind: String): Int = putKinds.count { it == kind }

    fun text(callId: String): String? = files.values.firstOrNull { it.file.kind == DriveNames.TEXT && it.file.callId == callId }?.bytes?.decodeToString()?.removePrefix("\uFEFF")

    override fun download(id: String, to: File, progress: (Long) -> Unit) {
        to.writeBytes(files[id]?.bytes ?: throw DriveError(DriveError.Kind.NOT_FOUND, "gone", 404))
    }

    override fun read(id: String): ByteArray {
        reads += id
        return files[id]?.bytes ?: throw DriveError(DriveError.Kind.NOT_FOUND, "gone", 404)
    }

    fun ofKind(kind: String): List<RemoteFile> = files.values.map { it.file }.filter { it.kind == kind }
}

class FakeHost(private val dir: File) : SyncHost {
    val calls = LinkedHashMap<String, CallRecord>()
    val transcripts = HashMap<String, Transcript>()
    val folderList = mutableListOf<Folder>()
    val playing = mutableSetOf<String>()
    var clock = 10 * 24 * 3600_000L
    var words = Samples.english()

    fun put(call: CallRecord, audio: ByteArray? = null, transcript: Transcript? = null) {
        if (audio != null) File(dir, call.audioFile).writeBytes(audio)
        if (transcript != null) transcripts[call.id] = transcript
        calls[call.id] = call
    }

    fun file(call: CallRecord) = File(dir, call.audioFile)

    override fun calls(): List<CallRecord> = calls.values.filter { it.deletedAt == null }.sortedByDescending { it.startedAt }
    override fun get(id: String): CallRecord? = calls[id]
    override fun allIds(): Set<String> = calls.keys.toSet()
    override fun transcript(id: String): Transcript? = transcripts[id]
    override fun folders(): List<Folder> = folderList.toList()

    override fun ensureFolder(id: String, name: String, icon: String?): String {
        folderList.firstOrNull { it.id == id }?.let { return it.id }
        folderList.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it.id }
        folderList += Folder(id, name, 0)
        return id
    }

    override fun localSize(call: CallRecord): Long = if (call.audioDeleted) 0L else file(call).let { if (it.isFile) it.length() else 0L }
    override fun openLocal(call: CallRecord): LocalAudio? = file(call).takeIf { !call.audioDeleted && it.isFile }?.let { LocalAudio(it) {} }
    override fun mime(call: CallRecord): String = "audio/ogg"

    override fun update(id: String, change: (CallRecord) -> CallRecord): CallRecord? {
        val next = calls[id]?.let(change) ?: return null
        calls[id] = next
        return next
    }

    override fun removeLocal(id: String, expectedBytes: Long): Boolean {
        val call = calls[id] ?: return false
        if (localSize(call) != expectedBytes) return false
        file(call).delete()
        calls[id] = call.copy(audioDeleted = true)
        return true
    }

    override fun add(record: CallRecord, transcript: Transcript?): Boolean {
        if (record.id in calls) return false
        calls[record.id] = record
        if (transcript != null) transcripts[record.id] = transcript
        return true
    }

    override fun busy(id: String): Boolean = id in playing

    override fun now(): Long = clock

    override fun words(): CallText.Words = words
}

object Samples {
    const val HOUR = 3600_000L

    private fun day(at: Long): String = java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.ENGLISH)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(at))

    fun english() = CallText.Words(
        me = "Me", them = "Caller", incoming = "Incoming call", outgoing = "Outgoing call", call = "Call", imported = "Imported recording",
        summary = "Summary", transcript = "Transcript",
        date = ::day, duration = { "Duration: $it" }, category = { "Category: $it" },
    )

    fun hebrew() = CallText.Words(
        me = "אני", them = "הצד השני", incoming = "שיחה נכנסת", outgoing = "שיחה יוצאת", call = "שיחה", imported = "הקלטה מיובאת",
        summary = "סיכום", transcript = "תמליל",
        date = { "8 בדצמבר 2026, 14:05" }, duration = { "משך: $it" }, category = { "קטגוריה: $it" },
    )

    fun call(id: String, startedAt: Long = 1_000_000L, pinned: Boolean = false, ext: String = "ogg") = CallRecord(
        id = id,
        startedAt = startedAt,
        endedAt = startedAt + 60_000,
        durationMs = 60_000,
        number = "+15550100",
        name = "Dana",
        direction = Direction.INCOMING,
        audioFile = "$id.$ext",
        codec = "opus",
        captureMode = 1,
        channels = 2,
        transcript = JobState.DONE,
        summary = "Talked about the delivery.",
        summaryState = JobState.DONE,
        summaryAt = startedAt + 120_000,
        pinned = pinned,
        headline = "Delivery on Monday",
    )

    fun transcript() = Transcript(
        packId = "en",
        language = "en",
        segments = listOf(
            Segment(0, 1500, Speaker.ME, "Hi, it is me."),
            Segment(1600, 4000, Speaker.THEM, "The parcel comes on Monday."),
        ),
        createdAt = 5L,
    )
}
