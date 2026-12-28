package app.shizutalk.drive

import java.io.File
import java.io.IOException

data class RemoteFile(
    val id: String,
    val name: String = "",
    val size: Long = 0,
    val md5: String? = null,
    val props: Map<String, String> = emptyMap(),
    val trashed: Boolean = false,
) {
    val callId: String? get() = props[DriveNames.PROP_CALL]
    val kind: String? get() = props[DriveNames.PROP_KIND]
}

data class Upload(
    val existingId: String?,
    val folderId: String,
    val name: String,
    val mime: String,
    val props: Map<String, String>,
)

class DriveError(val kind: Kind, message: String, val code: Int = 0, cause: Throwable? = null) : IOException(message, cause) {
    enum class Kind { AUTH, NOT_FOUND, FULL, TRANSIENT, OTHER }
}

class Stopped : IOException("stopped")

interface DriveClient {
    fun user(): String?
    fun findFolder(): RemoteFile?
    fun createFolder(): RemoteFile
    fun file(id: String): RemoteFile?
    fun list(folderId: String): List<RemoteFile>
    fun upload(target: Upload, source: File, progress: (Long) -> Unit): RemoteFile
    fun put(target: Upload, bytes: ByteArray): RemoteFile
    fun download(id: String, to: File, progress: (Long) -> Unit)
    fun read(id: String): ByteArray
}

object DriveNames {
    const val FOLDER = "ShizuTalk"
    const val FOLDER_MIME = "application/vnd.google-apps.folder"
    const val PROP_APP = "shizutalk"
    const val PROP_CALL = "call"
    const val PROP_KIND = "kind"
    const val ROOT = "root"
    const val AUDIO = "audio"
    const val META = "meta"
    const val TEXT = "text"
    const val PROP_OF = "of"

    fun audioProps(callId: String) = mapOf(PROP_APP to "call", PROP_CALL to callId, PROP_KIND to AUDIO)
    fun metaProps(callId: String) = mapOf(PROP_APP to "call", PROP_CALL to callId, PROP_KIND to META)
    fun textProps(callId: String, of: String) = mapOf(PROP_APP to "call", PROP_CALL to callId, PROP_KIND to TEXT, PROP_OF to of)
    val folderProps = mapOf(PROP_APP to ROOT)
}
