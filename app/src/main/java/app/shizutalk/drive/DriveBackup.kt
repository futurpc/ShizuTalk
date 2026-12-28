package app.shizutalk.drive

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Copies
import app.shizutalk.data.DriveCopy
import app.shizutalk.data.Folder
import app.shizutalk.data.Transcript
import java.io.File
import java.io.IOException

class LocalAudio(val file: File, private val done: () -> Unit) {
    fun release() = done()
}

interface SyncHost {
    fun calls(): List<CallRecord>
    fun get(id: String): CallRecord?
    fun allIds(): Set<String>
    fun transcript(id: String): Transcript?
    fun folders(): List<Folder>
    fun ensureFolder(id: String, name: String, icon: String?): String
    fun localSize(call: CallRecord): Long
    fun openLocal(call: CallRecord): LocalAudio?
    fun mime(call: CallRecord): String
    fun update(id: String, change: (CallRecord) -> CallRecord): CallRecord?
    fun removeLocal(id: String, expectedBytes: Long): Boolean
    fun busy(id: String): Boolean
    fun add(record: CallRecord, transcript: Transcript?): Boolean
    fun now(): Long
    fun words(): CallText.Words
}

class DriveBackup(
    private val drive: DriveClient,
    private val host: SyncHost,
    private val stopped: () -> Boolean = { false },
) {
    data class Progress(val done: Int, val total: Int, val current: Float)

    data class Result(
        val uploaded: Int,
        val removed: Int,
        val failed: Int,
        val deferred: Boolean,
        val error: DriveError?,
        val retryAt: Long? = null,
        val stuck: Int = 0,
    )

    data class Restored(val restored: Int, val failed: Int, val toPhone: List<String> = emptyList())

    private class Task(val id: String, val signature: String)

    private class Text(val call: CallRecord, val transcript: Transcript?, val sidecarMd5: String)

    private val words by lazy { host.words() }

    fun folder(known: String?, create: Boolean = true): String? {
        if (known != null) {
            val f = drive.file(known)
            if (f != null && !f.trashed) return known
        }
        drive.findFolder()?.let { return it.id }
        return if (create) drive.createFolder().id else null
    }

    private fun sidecar(call: CallRecord, transcript: Transcript?, folders: List<Folder>): ByteArray =
        Sidecar.encode(Sidecar.of(call, transcript, folders))

    private fun md5Of(call: CallRecord): String? = host.openLocal(call)?.let { local ->
        try {
            Sidecar.md5(local.file)
        } finally {
            local.release()
        }
    }

    fun removeCopy(id: String): Boolean {
        val call = host.get(id)?.takeIf { it.copyInDrive } ?: return false
        val copy = call.drive ?: return false
        val size = host.localSize(call)
        if (!SyncRules.audioCurrent(call, copy, size) || SyncRules.metaBusy(call) || host.busy(id)) return false
        val remote = copy.audioId?.let(drive::file) ?: return false
        if (remote.trashed || remote.md5 != copy.audioMd5 || md5Of(call) != copy.audioMd5) return false
        host.update(id) { it.copy(drive = it.drive?.copy(keepLocal = false)) }
        if (host.removeLocal(id, size)) return true
        host.update(id) { it.copy(drive = it.drive?.copy(keepLocal = copy.keepLocal)) }
        return false
    }

    fun run(folderId: String, options: SyncRules.Options, manual: Boolean = false, progress: (Progress) -> Unit = {}): Result {
        val remote = drive.list(folderId)
        val audio = remote.filter { it.kind == DriveNames.AUDIO }.groupBy { it.callId }
        val meta = remote.filter { it.kind == DriveNames.META }.groupBy { it.callId }
        val text = remote.filter { it.kind == DriveNames.TEXT }.groupBy { it.callId }
        val folders = host.folders()
        val now = host.now()
        val work = ArrayList<Task>()
        var deferred = false
        var retryAt: Long? = null
        var stuck = 0
        for (listed in host.calls()) {
            if (stopped()) throw Stopped()
            if (!SyncRules.eligible(listed, options)) continue
            val size = host.localSize(listed)
            val copy = SyncRules.reconcile(listed, size, audio[listed.id].orEmpty(), meta[listed.id].orEmpty(), text[listed.id].orEmpty()) { md5Of(listed) }
            val call = if (copy != listed.drive) host.update(listed.id) { if (it.drive == listed.drive) it.copy(drive = copy) else it } ?: listed else listed
            val transcript = if (SyncRules.metaBusy(call)) null else host.transcript(call.id)
            val md5 = if (SyncRules.metaBusy(call)) null else Sidecar.md5(sidecar(call, transcript, folders))
            val needed = SyncRules.needsAudio(call, call.drive, size, options) ||
                (md5 != null && SyncRules.needsMeta(call, call.drive, md5, options)) ||
                (md5 != null && SyncRules.needsText(call, call.drive, md5, CallText.wanted(call, transcript), options)) ||
                (size > 0 && !options.keepOnPhone && call.drive?.keepLocal != true && !SyncRules.metaBusy(call) && SyncRules.settled(call, now))
            if (SyncRules.waitsToRemove(call, size, options, now)) deferred = true
            if (!needed && call.drive?.requested == true) host.update(call.id) { SyncRules.fulfilled(it, size, md5) }
            if (!needed) continue
            val signature = SyncRules.signature(call, size, md5)
            val wait = SyncRules.retryAt(call.drive, signature, manual)
            when {
                wait == null || wait <= now -> work += Task(call.id, signature)
                wait == Long.MAX_VALUE -> stuck++
                else -> retryAt = minOf(retryAt ?: wait, wait)
            }
        }
        var uploaded = 0
        var removed = 0
        var failed = 0
        var error: DriveError? = null
        work.forEachIndexed { i, task ->
            if (stopped()) throw Stopped()
            progress(Progress(i, work.size, 0f))
            var problem: DriveError? = null
            try {
                val outcome = sync(task.id, folderId, options, now) { f -> progress(Progress(i, work.size, f)) }
                if (outcome.uploaded) uploaded++
                if (outcome.removed) removed++
                if (outcome.waiting) deferred = true
                host.update(task.id) { c -> c.drive?.takeIf { it.failures > 0 }?.let { c.copy(drive = SyncRules.cleared(it)) } ?: c }
            } catch (e: Stopped) {
                throw e
            } catch (e: DriveError) {
                if (e.kind == DriveError.Kind.AUTH || e.kind == DriveError.Kind.FULL) throw e
                problem = e
            } catch (e: IOException) {
                problem = DriveError(DriveError.Kind.TRANSIENT, e.message ?: e.javaClass.simpleName, cause = e)
            }
            if (problem != null) {
                failed++
                error = problem
                val after = host.update(task.id) { it.copy(drive = SyncRules.failed(it.drive, task.signature, now)) }?.drive
                when {
                    SyncRules.stuck(after) -> stuck++
                    after != null -> retryAt = minOf(retryAt ?: Long.MAX_VALUE, after.failedAt + SyncRules.retryDelay(after.failures))
                }
            }
        }
        progress(Progress(work.size, work.size, 0f))
        return Result(uploaded, removed, failed, deferred, error, retryAt, stuck)
    }

    private class Outcome(val uploaded: Boolean, val removed: Boolean, val waiting: Boolean = false)

    private fun sync(id: String, folderId: String, options: SyncRules.Options, now: Long, progress: (Float) -> Unit): Outcome {
        var call = host.get(id) ?: return Outcome(false, false)
        if (!SyncRules.eligible(call, options)) return Outcome(false, false)
        var uploaded = false
        var sentMd5: String? = null
        var size = host.localSize(call)
        if (SyncRules.needsAudio(call, call.drive, size, options)) {
            val local = host.openLocal(call) ?: throw IOException("recording unreadable")
            try {
                val file = local.file
                val bytes = file.length()
                val md5 = Sidecar.md5(file)
                val target = Upload(call.drive?.audioId, folderId, Copies.fileName(call), host.mime(call), DriveNames.audioProps(call.id))
                val sending = { sent: Long ->
                    if (stopped()) throw Stopped()
                    progress(if (bytes > 0) sent.toFloat() / bytes else 0f)
                }
                val up = try {
                    drive.upload(target, file, sending)
                } catch (e: DriveError) {
                    if (e.kind != DriveError.Kind.NOT_FOUND || target.existingId == null) throw e
                    drive.upload(target.copy(existingId = null), file, sending)
                }
                if (up.size != bytes || up.md5 != md5) {
                    host.update(id) { it.copy(drive = (it.drive ?: DriveCopy()).copy(audioId = up.id, audioBytes = 0, audioMd5 = null)) }
                    throw DriveError(DriveError.Kind.TRANSIENT, "upload check failed")
                }
                val fileName = call.audioFile
                call = host.update(id) {
                    it.copy(drive = (it.drive ?: DriveCopy()).copy(audioId = up.id, audioBytes = bytes, audioFile = fileName, audioMd5 = md5))
                } ?: return Outcome(true, false)
                uploaded = true
                sentMd5 = md5
            } finally {
                local.release()
            }
            size = host.localSize(call)
        }
        var sidecarMd5: String? = null
        var text: Text? = null
        if (!SyncRules.metaBusy(call)) {
            val transcript = host.transcript(call.id)
            val bytes = sidecar(call, transcript, host.folders())
            val md5 = Sidecar.md5(bytes)
            sidecarMd5 = md5
            if (SyncRules.needsMeta(call, call.drive, md5, options)) {
                val target = Upload(call.drive?.metaId, folderId, metaName(call), Sidecar.MIME, DriveNames.metaProps(call.id))
                val up = try {
                    drive.put(target, bytes)
                } catch (e: DriveError) {
                    if (e.kind != DriveError.Kind.NOT_FOUND || target.existingId == null) throw e
                    drive.put(target.copy(existingId = null), bytes)
                }
                call = host.update(id) { it.copy(drive = (it.drive ?: DriveCopy()).copy(metaId = up.id, metaMd5 = md5)) } ?: return Outcome(uploaded, false)
                uploaded = true
            }
            if (SyncRules.needsText(call, call.drive, md5, CallText.wanted(call, transcript), options)) text = Text(call, transcript, md5)
        }
        if (call.drive?.requested == true) call = host.update(id) { SyncRules.fulfilled(it, size, sidecarMd5) } ?: call
        val outcome = free(id, call, size, sentMd5, sidecarMd5, options, now, uploaded)
        return if (text != null && writeText(text, folderId)) Outcome(true, outcome.removed, outcome.waiting) else outcome
    }

    private fun free(id: String, call: CallRecord, size: Long, sentMd5: String?, sidecarMd5: String?, options: SyncRules.Options, now: Long, uploaded: Boolean): Outcome {
        if (!SyncRules.mayRemove(call, call.drive, size, sidecarMd5, options, now)) return Outcome(uploaded, false)
        if (host.busy(id)) return Outcome(uploaded, false, waiting = true)
        val inDrive = call.drive?.audioMd5
        if ((sentMd5 ?: md5Of(call)) != inDrive) {
            host.update(id) { c -> c.drive?.takeIf { it.audioMd5 == inDrive }?.let { c.copy(drive = it.copy(audioBytes = 0, audioMd5 = null)) } ?: c }
            return Outcome(uploaded, false, waiting = true)
        }
        return Outcome(uploaded, host.removeLocal(id, size))
    }

    private fun writeText(text: Text, folderId: String): Boolean {
        val call = text.call
        val current = host.get(call.id) ?: return false
        val bytes = CallText.encode(call, text.transcript, category(call, host.folders()), words)
        val target = Upload(current.drive?.textId, folderId, textName(call), CallText.MIME, DriveNames.textProps(call.id, text.sidecarMd5))
        val up = try {
            drive.put(target, bytes)
        } catch (e: DriveError) {
            if (e.kind != DriveError.Kind.NOT_FOUND || target.existingId == null) throw e
            drive.put(target.copy(existingId = null), bytes)
        }
        return host.update(call.id) { it.copy(drive = (it.drive ?: DriveCopy()).copy(textId = up.id, textOf = text.sidecarMd5)) } != null
    }

    fun scan(folderId: String): List<SyncRules.Restorable> {
        val active = host.calls().map { it.id }.toSet()
        return SyncRules.restorable(drive.list(folderId), active, host.allIds() - active)
    }

    fun restore(items: List<SyncRules.Restorable>, progress: (Int) -> Unit = {}): Restored {
        var restored = 0
        var failed = 0
        val toPhone = ArrayList<String>()
        items.forEachIndexed { i, item ->
            if (stopped()) throw Stopped()
            progress(i)
            try {
                val bytes = drive.read(item.meta.id)
                val sidecar = Sidecar.decode(bytes)
                val existing = sidecar?.let { host.get(it.id) }
                if (sidecar == null || sidecar.id != item.meta.callId) {
                    failed++
                } else if (existing == null) {
                    val folderId = sidecar.category?.let { host.ensureFolder(it.id, it.name, it.icon) }
                    val audio = SyncRules.restoredAudio(item.audio, sidecar.audioMd5)
                    if (host.add(sidecar.toRecord(audio, item.meta, Sidecar.md5(bytes), folderId), sidecar.transcript)) restored++
                } else if (existing.deletedAt != null) {
                    val size = host.localSize(existing)
                    val back = host.update(existing.id) { if (it.deletedAt == null) it else SyncRules.outOfBin(it, item, sidecar.audioMd5, size) }
                    if (back != null && back.deletedAt == null) {
                        restored++
                        if (size <= 0 && back.onlyInDrive) toPhone += back.id
                    }
                }
            } catch (e: DriveError) {
                if (e.kind == DriveError.Kind.AUTH) throw e
                failed++
            } catch (e: Stopped) {
                throw e
            } catch (e: IOException) {
                failed++
            }
        }
        progress(items.size)
        return Restored(restored, failed, toPhone)
    }

    companion object {
        fun metaName(call: CallRecord): String = Copies.fileName(call).substringBeforeLast('.') + ".json"
        fun textName(call: CallRecord): String = Copies.fileName(call).substringBeforeLast('.') + ".txt"
        fun category(call: CallRecord, folders: List<Folder>): String? = call.folderId?.let { id -> folders.firstOrNull { it.id == id }?.name }
    }
}
