package app.shizutalk.drive

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.DriveCopy
import app.shizutalk.data.Folder
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Transcript
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.MessageDigest

@Serializable
data class SidecarCategory(val id: String, val name: String, val icon: String? = null)

@Serializable
data class Sidecar(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val id: String,
    val number: String? = null,
    val contactName: String? = null,
    val customName: String? = null,
    val direction: Direction = Direction.UNKNOWN,
    val appPackage: String? = null,
    val startedAt: Long,
    val endedAt: Long = 0,
    val durationMs: Long = 0,
    val audioFile: String,
    val codec: String? = null,
    val channels: Int = 1,
    val captureMode: Int = 0,
    val fellBackAtMs: Long = -1,
    val monoSetting: Boolean? = null,
    val sideBalanceDb: Float? = null,
    val imported: Boolean = false,
    val importKey: String? = null,
    val noSpeech: Boolean = false,
    val pinned: Boolean = false,
    val category: SidecarCategory? = null,
    val description: String? = null,
    val descriptionEdited: Boolean = false,
    val summary: String? = null,
    val summaryAt: Long = 0,
    val transcript: Transcript? = null,
    val audioMd5: String? = null,
) {
    fun toRecord(audio: RemoteFile?, meta: RemoteFile, metaMd5: String, folderId: String?): CallRecord = CallRecord(
        id = id,
        startedAt = startedAt,
        endedAt = endedAt,
        durationMs = durationMs,
        number = number,
        name = contactName,
        direction = direction,
        appPackage = appPackage,
        audioFile = audioFile,
        codec = codec,
        captureMode = captureMode,
        channels = channels,
        fellBackAtMs = fellBackAtMs,
        monoSetting = monoSetting,
        transcript = if (transcript != null) JobState.DONE else JobState.NONE,
        summary = summary,
        summaryState = if (summary != null) JobState.DONE else JobState.NONE,
        summaryAt = summaryAt,
        imported = imported,
        noSpeech = noSpeech,
        audioDeleted = true,
        folderId = folderId,
        customName = customName,
        pinned = pinned,
        sideBalanceDb = sideBalanceDb,
        headline = description,
        headlineEdited = descriptionEdited,
        importKey = importKey,
        drive = DriveCopy(
            audioId = audio?.id,
            audioBytes = audio?.size ?: 0,
            audioFile = audioFile.takeIf { audio != null },
            metaId = meta.id,
            metaMd5 = metaMd5,
            audioMd5 = audio?.md5,
        ),
    )

    companion object {
        const val FORMAT = "shizutalk-call"
        const val VERSION = 1
        const val MIME = "application/json"
        private val json = Json { encodeDefaults = true; explicitNulls = false; ignoreUnknownKeys = true; prettyPrint = true }

        fun of(call: CallRecord, transcript: Transcript?, folders: List<Folder>): Sidecar = Sidecar(
            id = call.id,
            number = call.number,
            contactName = call.name,
            customName = call.customName,
            direction = call.direction,
            appPackage = call.appPackage,
            startedAt = call.startedAt,
            endedAt = call.endedAt,
            durationMs = call.durationMs,
            audioFile = call.audioFile,
            codec = call.codec,
            channels = call.channels,
            captureMode = call.captureMode,
            fellBackAtMs = call.fellBackAtMs,
            monoSetting = call.monoSetting,
            sideBalanceDb = call.sideBalanceDb,
            imported = call.imported,
            importKey = call.importKey,
            noSpeech = call.noSpeech,
            pinned = call.pinned,
            category = call.folderId?.let { id -> folders.firstOrNull { it.id == id }?.let { SidecarCategory(it.id, it.name, it.icon) } },
            description = call.headline,
            descriptionEdited = call.headlineEdited,
            summary = call.summary,
            summaryAt = call.summaryAt,
            transcript = transcript,
            audioMd5 = call.drive?.audioMd5,
        )

        fun encode(sidecar: Sidecar): ByteArray = json.encodeToString(serializer(), sidecar).encodeToByteArray()

        fun decode(bytes: ByteArray): Sidecar? = runCatching {
            val tree = json.parseToJsonElement(bytes.decodeToString()).jsonObject
            if (tree["format"]?.jsonPrimitive?.contentOrNull != FORMAT) null else json.decodeFromJsonElement(serializer(), tree)
        }.getOrNull()?.takeIf { SAFE_ID.matches(it.id) && it.id != "folders" && it.audioFile.startsWith("${it.id}.") && it.audioFile.removePrefix("${it.id}.") in AUDIO_EXTENSIONS }?.bounded()

        private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,80}")
        private val AUDIO_EXTENSIONS = setOf("ogg", "opus", "oga", "m4a", "mp4", "aac", "mp3", "wav", "amr", "3gp", "flac", "webm")
        internal const val MAX_NAME = 200
        private const val MAX_ICON = 40
        internal const val MAX_DESCRIPTION = 1000
        internal const val MAX_SUMMARY = 20_000
        internal const val MAX_LINE = 10_000
        internal const val MAX_WORDS = 200_000
        internal const val MAX_TRANSCRIPT = 500_000

        private fun Sidecar.bounded(): Sidecar = copy(
            number = number?.take(MAX_NAME),
            contactName = contactName?.take(MAX_NAME),
            customName = customName?.take(MAX_NAME),
            appPackage = appPackage?.take(MAX_NAME),
            category = category?.takeIf { SAFE_ID.matches(it.id) && it.id != "folders" && it.name.isNotBlank() }?.let { it.copy(name = it.name.take(MAX_NAME), icon = it.icon?.takeIf { icon -> icon.isNotBlank() && icon.length <= MAX_ICON }) },
            description = description?.take(MAX_DESCRIPTION),
            summary = summary?.take(MAX_SUMMARY),
            transcript = transcript?.let { it.copy(segments = lines(it.segments), dropped = lines(it.dropped)) },
        )

        private fun lines(segments: List<Segment>): List<Segment> {
            val out = ArrayList<Segment>(segments.size)
            var total = 0
            for (s in segments) {
                val line = when {
                    s.text.length > MAX_LINE -> s.copy(text = s.text.take(MAX_LINE), words = null)
                    (s.words?.length ?: 0) > MAX_WORDS -> s.copy(words = null)
                    else -> s
                }
                total += line.text.length + 1
                if (total > MAX_TRANSCRIPT) break
                out += line
            }
            return out
        }

        fun md5(bytes: ByteArray): String = hex(MessageDigest.getInstance("MD5").digest(bytes))

        fun md5(file: File): String {
            val digest = MessageDigest.getInstance("MD5")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return hex(digest.digest())
        }

        private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
    }
}
