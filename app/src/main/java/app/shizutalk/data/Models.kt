package app.shizutalk.data

import app.shizutalk.calls.CallAppNames
import kotlinx.serialization.Serializable

@Serializable
enum class Direction { INCOMING, OUTGOING, UNKNOWN }

@Serializable
enum class JobState { NONE, QUEUED, RUNNING, DONE, FAILED }

@Serializable
data class CallRecord(
    val id: String,
    val startedAt: Long,
    val endedAt: Long = 0,
    val durationMs: Long = 0,
    val number: String? = null,
    val name: String? = null,
    val direction: Direction = Direction.UNKNOWN,
    val audioFile: String,
    val codec: String? = null,

    val captureMode: Int = 0,
    val channels: Int = 1,
    val peakLeft: Float = 0f,
    val peakRight: Float = 0f,
    val fellBackAtMs: Long = -1,
    val error: String? = null,
    val transcript: JobState = JobState.NONE,
    val transcriptError: String? = null,
    val summary: String? = null,
    val summaryState: JobState = JobState.NONE,
    val summaryError: String? = null,
    val summaryAt: Long = 0,

    val imported: Boolean = false,
    val noSpeech: Boolean = false,
    val copyUri: String? = null,
    val audioDeleted: Boolean = false,
    val folderId: String? = null,
    val customName: String? = null,
    val pinned: Boolean = false,
    val deletedAt: Long? = null,
    val sideBalanceDb: Float? = null,
    val headline: String? = null,
    val headlineEdited: Boolean = false,
    val audioUri: String? = null,
    val audioMissing: Boolean = false,
    val importKey: String? = null,
    val drive: DriveCopy? = null,
    val appPackage: String? = null,
    val monoSetting: Boolean? = null,
    val wifiAtMs: Long = -1,
    val askedLanguage: String? = null,
) {
    val inProgress: Boolean get() = endedAt == 0L && error == null
    val inDrive: Boolean get() = drive?.audioId != null
    val onlyInDrive: Boolean get() = audioDeleted && drive?.audioId != null
    val copyInDrive: Boolean get() = !audioDeleted && !inProgress && drive != null && drive.audioId != null && drive.audioMd5 != null && drive.audioFile == audioFile
    val title: String get() = customName?.takeIf { it.isNotBlank() } ?: name?.takeIf { it.isNotBlank() } ?: number?.takeIf { it.isNotBlank() } ?: appTitle ?: unknownTitle

    val appName: String? get() = appPackage?.takeIf { it.isNotBlank() }?.let(appNames)

    val titledByApp: Boolean get() = customName.isNullOrBlank() && name.isNullOrBlank() && number.isNullOrBlank() && appTitle != null

    private val appTitle: String? get() = appName?.let { app -> appCallTitle.takeIf { it.isNotBlank() }?.format(app) }

    val sidesSeparated: Boolean get() = captureMode == 1 && channels == 2 && fellBackAtMs < 0

    val needsHeadline: Boolean get() = !headlineEdited && headline == null && summaryState == JobState.DONE && !summary.isNullOrBlank()

    fun withHeadline(text: String?): CallRecord {
        val value = text?.let(Notes::tidy)?.takeIf { it.isNotEmpty() }
        val next = when {
            value == null -> copy(headline = null, headlineEdited = false)
            value == headline?.let(Notes::tidy) -> this
            else -> copy(headline = value, headlineEdited = true)
        }
        return if (next == this) this else next
    }

    companion object {
        @Volatile var unknownTitle: String = ""
        @Volatile var appCallTitle: String = ""
        @Volatile var appNames: (String) -> String = CallAppNames::fallback
    }
}

@Serializable
data class DriveCopy(
    val audioId: String? = null,
    val audioBytes: Long = 0,
    val audioFile: String? = null,
    val metaId: String? = null,
    val metaMd5: String? = null,
    val keepLocal: Boolean = false,
    val audioMd5: String? = null,
    val failures: Int = 0,
    val failedAt: Long = 0,
    val failedOn: String? = null,
    val requested: Boolean = false,
    val textId: String? = null,
    val textOf: String? = null,
)

@Serializable
enum class Speaker { ME, THEM, UNKNOWN }

@Serializable
data class Segment(val startMs: Long, val endMs: Long, val speaker: Speaker, val text: String, val words: String? = null)

@Serializable
data class Transcript(
    val packId: String,
    val language: String,
    val segments: List<Segment>,
    val createdAt: Long,
    val edited: Boolean = false,
    val editedAt: Long = 0,
    val silent: Boolean = false,
    val dropped: List<Segment> = emptyList(),
    val detected: Float? = null,
) {
    val text: String get() = segments.joinToString(" ") { it.text }
    val labeled: Boolean get() = segments.any { it.speaker != Speaker.UNKNOWN }
}

@Serializable
data class Folder(
    val id: String,
    val name: String,
    val createdAt: Long,
    val contacts: List<FolderContact> = emptyList(),
    val rules: List<CategoryRule> = emptyList(),
    val icon: String? = null,
)

@Serializable
data class FolderContact(val name: String? = null, val numbers: List<String>)

@Serializable
data class CategoryRule(
    val words: List<String> = emptyList(),
    val contact: FolderContact? = null,
    val direction: Direction? = null,
    val minMs: Long? = null,
    val maxMs: Long? = null,
    val contacts: List<FolderContact> = emptyList(),
    val apps: List<String> = emptyList(),
) {
    val people: List<FolderContact> get() = listOfNotNull(contact) + contacts
    private val open: Boolean get() = words.isEmpty() && direction == null && minMs == null && maxMs == null && apps.isEmpty()
    val empty: Boolean get() = open && people.isEmpty()
    val onlyPeople: Boolean get() = open && people.isNotEmpty()
    fun withPeople(people: List<FolderContact>) = copy(contact = null, contacts = people)
    fun withApp(app: String, on: Boolean) = copy(apps = if (on) (apps + app).distinct() else apps - app)

    companion object {
        const val PHONE = "phone"
    }
}
