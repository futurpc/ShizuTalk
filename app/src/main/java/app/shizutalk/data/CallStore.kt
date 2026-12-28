package app.shizutalk.data

import android.content.Context
import android.telephony.PhoneNumberUtils
import app.shizutalk.drive.DriveFetch
import app.shizutalk.search.AiSearch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File

object CallStore {
    internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; prettyPrint = false }
    @Volatile var onChange: ((String) -> Unit)? = null
    @Volatile var onText: ((String) -> Unit)? = null
    private lateinit var dir: File
    private lateinit var appContext: Context
    private val _all = MutableStateFlow<List<CallRecord>>(emptyList())
    private val _calls = MutableStateFlow<List<CallRecord>>(emptyList())
    val calls: StateFlow<List<CallRecord>> = _calls
    private val _bin = MutableStateFlow<List<CallRecord>>(emptyList())
    val bin: StateFlow<List<CallRecord>> = _bin
    private val _folders = MutableStateFlow<List<Folder>>(emptyList())
    val folders: StateFlow<List<Folder>> = _folders

    fun init(context: Context) {
        if (::dir.isInitialized) return
        appContext = context.applicationContext
        dir = File(context.filesDir, "calls").apply { mkdirs() }
        reload()
    }

    @Synchronized
    fun reload() {
        val list = dir.listFiles { f -> f.name.endsWith(".json") && !f.name.endsWith(".transcript.json") }
            ?.mapNotNull { f -> runCatching { json.decodeFromString<CallRecord>(f.readText()) }.getOrNull() }
            .orEmpty()
        publish(list)
        val f = File(dir, "folders.json")
        _folders.value = if (f.isFile) runCatching { json.decodeFromString<List<Folder>>(f.readText()) }.getOrDefault(emptyList()) else emptyList()
    }

    private fun publish(list: List<CallRecord>) {
        val sorted = list.sortedByDescending { it.startedAt }
        _all.value = sorted
        _calls.value = sorted.filter { it.deletedAt == null }
        _bin.value = sorted.filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }
    }

    @Synchronized
    private fun saveFolders(list: List<Folder>) {
        val sorted = list.sortedBy { it.name.lowercase() }
        val tmp = File(dir, "folders.json.tmp")
        tmp.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Folder.serializer()), sorted))
        tmp.renameTo(File(dir, "folders.json"))
        _folders.value = sorted
    }

    @Synchronized
    fun createFolder(name: String, icon: String? = null): Folder {
        val folder = Folder("f" + System.currentTimeMillis().toString(36), name.trim(), System.currentTimeMillis(), icon = icon)
        saveFolders(_folders.value + folder)
        return folder
    }

    @Synchronized
    fun ensureFolder(id: String, name: String, icon: String? = null): String {
        val current = _folders.value
        current.firstOrNull { it.id == id }?.let { return it.id }
        current.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }?.let { return it.id }
        saveFolders(current + Folder(id, name.trim(), System.currentTimeMillis(), icon = icon))
        return id
    }

    @Synchronized
    fun editFolder(id: String, name: String, icon: String?) {
        saveFolders(_folders.value.map { if (it.id == id) it.copy(name = name.trim(), icon = icon) else it })
    }

    @Synchronized
    fun deleteFolder(id: String) {
        _all.value.filter { it.folderId == id }.forEach { call -> update(call.id) { it.copy(folderId = null) } }
        saveFolders(_folders.value.filterNot { it.id == id })
    }

    fun move(ids: Collection<String>, folderId: String?) {
        ids.forEach { id -> update(id) { it.copy(folderId = folderId) } }
    }

    fun addEarlier(ids: Collection<String>, folderId: String) {
        ids.forEach { id -> update(id) { if (it.folderId == null && _folders.value.any { f -> f.id == folderId }) it.copy(folderId = folderId) else it } }
    }

    fun trash(ids: Collection<String>, now: Long = System.currentTimeMillis()) {
        ids.forEach { id ->
            update(id) { if (it.inProgress) it else it.copy(deletedAt = now) }
            ShareCache.remove(appContext, id)
            DriveFetch.forget(appContext, id)
        }
    }

    fun restore(ids: Collection<String>) {
        ids.forEach { id -> update(id) { it.copy(deletedAt = null) } }
    }

    fun emptyBin() {
        _bin.value.map { it.id }.forEach(::delete)
    }

    fun setPinned(ids: Collection<String>, pinned: Boolean) {
        ids.forEach { id -> update(id) { it.copy(pinned = pinned) } }
    }

    fun rename(id: String, name: String?) {
        update(id) { it.copy(customName = name?.trim()?.takeIf { n -> n.isNotEmpty() }) }
    }

    fun setHeadline(id: String, text: String?) {
        update(id) { it.withHeadline(text) }
    }

    fun get(id: String): CallRecord? = _all.value.firstOrNull { it.id == id }

    fun audio(record: CallRecord): File = File(dir, record.audioFile)

    fun newAudioFile(id: String, ext: String = "ogg"): File = File(dir, "$id.$ext")

    @Suppress("DEPRECATION")
    fun sameNumber(a: String, b: String): Boolean = PhoneNumberUtils.compare(appContext, a, b)

    @Synchronized
    fun setRule(folderId: String, old: CategoryRule?, new: CategoryRule) = saveFolders(FolderRules.setRule(_folders.value, folderId, old, new, ::sameNumber))

    fun fileByWords(id: String, transcript: Transcript) {
        runCatching {
            val call = get(id) ?: return
            val folderId = FolderRules.folderByWords(_folders.value, call, transcript, ::sameNumber) ?: return
            addEarlier(listOf(id), folderId)
        }
    }

    @Synchronized
    fun save(call: CallRecord): Boolean {
        val record = runCatching { FolderRules.filed(get(call.id), call, _folders.value, ::sameNumber) }.getOrDefault(call)
        val f = File(dir, "${record.id}.json")
        val tmp = File(dir, "${record.id}.json.tmp")
        tmp.writeText(json.encodeToString(CallRecord.serializer(), record))
        if (!tmp.renameTo(f) && !tmp.renameTo(f)) {
            tmp.delete()
            return false
        }
        publish(_all.value.filterNot { it.id == record.id } + record)
        onChange?.invoke(record.id)
        onText?.invoke(record.id)
        return true
    }

    @Synchronized
    fun update(id: String, change: (CallRecord) -> CallRecord): CallRecord? {
        val current = get(id) ?: return null
        val next = change(current)
        if (next === current) return current
        return if (save(next)) next else current
    }

    fun transcript(id: String): Transcript? {
        val f = File(dir, "$id.transcript.json")
        if (!f.isFile) return null
        return runCatching { json.decodeFromString<Transcript>(f.readText()) }.getOrNull()
    }

    fun textBytes(id: String): Long = File(dir, "$id.json").length() + File(dir, "$id.transcript.json").length()

    fun transcriptModified(id: String): Long = File(dir, "$id.transcript.json").lastModified()

    fun saveTranscript(id: String, transcript: Transcript) {
        File(dir, "$id.transcript.json").writeText(json.encodeToString(Transcript.serializer(), transcript))
        onChange?.invoke(id)
        onText?.invoke(id)
    }

    @Synchronized
    fun add(record: CallRecord, transcript: Transcript?): Boolean {
        if (get(record.id) != null) return false
        if (transcript != null) File(dir, "${record.id}.transcript.json").writeText(json.encodeToString(Transcript.serializer(), transcript))
        return save(record)
    }

    @Synchronized
    fun deleteAudio(id: String) {
        val record = get(id) ?: return
        File(dir, record.audioFile).delete()
        record.audioUri?.let { Recordings.delete(appContext, it) }
        save(record.copy(audioDeleted = true, audioUri = null, audioMissing = false))
        ShareCache.remove(appContext, id)
        DriveFetch.forget(appContext, id)
    }

    @Synchronized
    fun delete(id: String) {
        val record = get(id)
        record?.let { File(dir, it.audioFile).delete() }
        record?.copyUri?.let { Recordings.delete(appContext, it) }
        record?.audioUri?.let { Recordings.delete(appContext, it) }
        File(dir, "$id.json").delete()
        File(dir, "$id.transcript.json").delete()
        ShareCache.remove(appContext, id)
        DriveFetch.forget(appContext, id)
        publish(_all.value.filterNot { it.id == id })
        AiSearch.forget(id)
    }
}
