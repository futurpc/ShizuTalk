package app.shizutalk.drive

import android.content.Context
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.FolderMoves
import app.shizutalk.player.Playback
import app.shizutalk.work.ShownError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

object DriveFetch {
    data class State(val fraction: Float?, val toPhone: Boolean, val error: String? = null) {
        val running: Boolean get() = error == null
    }

    private const val LIMIT_BYTES = 300L * 1024 * 1024
    internal const val MAX_BYTES = 2L * 1024 * 1024 * 1024
    private const val KEEP_MS = 3 * 24 * 3600_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val slots = Semaphore(2)
    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> = _states
    private val _fetched = MutableStateFlow(0)
    val fetched: StateFlow<Int> = _fetched
    private val wantPhone = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var dir: File? = null

    private fun dir(context: Context): File = dir ?: File(context.cacheDir, "drive")

    fun init(context: Context) {
        val d = dir(context)
        dir = d
        scope.launch {
            val old = System.currentTimeMillis() - KEEP_MS
            val needed = (CallStore.calls.value + CallStore.bin.value).filter { it.onlyInDrive }.map { it.audioFile }.toSet()
            d.listFiles()?.forEach { if (it.lastModified() < old || it.name !in needed) it.delete() }
        }
    }

    fun cached(call: CallRecord): File? {
        val d = dir ?: return null
        val f = File(d, call.audioFile)
        val expected = call.drive?.audioBytes ?: 0L
        return f.takeIf { it.isFile && it.length() > 0 && (expected <= 0 || it.length() == expected) }
    }

    private fun set(id: String, state: State?) {
        _states.value = if (state == null) _states.value - id else _states.value + (id to state)
    }

    fun forget(context: Context, callId: String) = forget(dir(context), callId)

    internal fun forget(dir: File, callId: String) {
        dir.listFiles()?.forEach { if (it.name.startsWith("$callId.")) it.delete() }
    }

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    internal fun limit(expected: Long, free: Long): Long? = when {
        expected > MAX_BYTES || expected > free -> null
        expected > 0 -> expected
        else -> minOf(MAX_BYTES, free)
    }

    fun dismiss(id: String) {
        if (_states.value[id]?.running == false) set(id, null)
    }

    fun start(context: Context, call: CallRecord, toPhone: Boolean) {
        val app = context.applicationContext
        val current = _states.value[call.id]
        if (current?.running == true) {
            if (toPhone) {
                wantPhone += call.id
                set(call.id, current.copy(toPhone = true))
            }
            return
        }
        val remoteId = call.drive?.audioId ?: return
        if (toPhone) wantPhone += call.id
        set(call.id, State(null, toPhone))
        scope.launch {
            try {
                val file = cached(call) ?: if (toPhone) slots.withPermit { cached(call) ?: download(app, call, remoteId) } else download(app, call, remoteId)
                if (CallStore.get(call.id) == null || !DrivePrefs.get(app).connected) forget(app, call.id)
                else if (call.id in wantPhone) keepOnPhone(app, call, file)
                set(call.id, null)
                _fetched.value++
            } catch (e: Throwable) {
                set(call.id, State(null, call.id in wantPhone, DriveSync.message(app, e)))
            } finally {
                wantPhone -= call.id
            }
        }
    }

    suspend fun <T> borrow(context: Context, call: CallRecord, use: (File) -> T): T {
        val app = context.applicationContext
        val remoteId = call.drive?.audioId ?: throw DriveError(DriveError.Kind.NOT_FOUND, app.getString(R.string.drive_error_missing))
        claim(call.id)
        try {
            val file = cached(call) ?: download(app, call, remoteId).also { _fetched.value++ }
            return use(file)
        } finally {
            set(call.id, null)
            if (wantPhone.remove(call.id)) CallStore.get(call.id)?.let { start(app, it, toPhone = true) }
        }
    }

    private suspend fun claim(id: String) {
        while (true) {
            val now = _states.value
            if (now[id]?.running == true) states.first { it[id]?.running != true }
            else if (_states.compareAndSet(now, now + (id to State(null, id in wantPhone)))) return
        }
    }

    fun toPhone(context: Context, calls: List<CallRecord>): List<String> {
        val wanted = calls.filter { it.onlyInDrive }
        wanted.forEach { start(context, it, toPhone = true) }
        return wanted.map { it.id }
    }

    private fun download(context: Context, call: CallRecord, remoteId: String): File {
        val d = dir ?: throw DriveError(DriveError.Kind.OTHER, "no cache")
        d.mkdirs()
        val client = DriveSync.client(context) ?: throw DriveError(DriveError.Kind.AUTH, context.getString(R.string.drive_error_auth))
        val expected = call.drive?.audioBytes ?: 0L
        val limit = limit(expected, d.usableSpace) ?: throw ShownError(R.string.error_no_space)
        val part = File(d, call.audioFile + ".part")
        try {
            client.download(remoteId, part) { got ->
                if (got > limit) throw DriveError(DriveError.Kind.OTHER, "download too large")
                set(call.id, State(if (expected > 0) (got.toFloat() / expected).coerceIn(0f, 1f) else null, call.id in wantPhone))
            }
            if (part.length() == 0L || (expected > 0 && part.length() != expected)) throw DriveError(DriveError.Kind.TRANSIENT, "incomplete download")
            val md5 = call.drive?.audioMd5
            if (md5 != null && Sidecar.md5(part) != md5) throw DriveError(DriveError.Kind.TRANSIENT, "download check failed")
            val target = File(d, call.audioFile)
            target.delete()
            if (!part.renameTo(target)) throw DriveError(DriveError.Kind.OTHER, "cache write failed")
            trim(target)
            return target
        } finally {
            part.delete()
        }
    }

    private fun trim(keep: File) {
        val files = dir?.listFiles()?.filter { it.isFile && it != keep && !it.name.endsWith(".part") }?.sortedByDescending { it.lastModified() } ?: return
        val old = System.currentTimeMillis() - KEEP_MS
        var total = keep.length()
        files.forEach { f ->
            total += f.length()
            if (total > LIMIT_BYTES || f.lastModified() < old) f.delete()
        }
    }

    private fun keepOnPhone(context: Context, call: CallRecord, cached: File) {
        val ok = FolderMoves.exclusive {
            val current = CallStore.get(call.id) ?: return@exclusive false
            if (!current.audioDeleted || current.audioFile != call.audioFile) return@exclusive !current.audioDeleted
            val target = CallStore.audio(current)
            val tmp = File(target.parentFile, target.name + ".in")
            val copied = runCatching { cached.copyTo(tmp, overwrite = true).length() == cached.length() }.getOrDefault(false)
            if (!copied || !tmp.renameTo(target)) {
                tmp.delete()
                return@exclusive false
            }
            val saved = CallStore.update(call.id) {
                if (!it.audioDeleted || it.audioFile != call.audioFile) it
                else it.copy(audioDeleted = false, audioMissing = false, audioUri = null, drive = it.drive?.copy(keepLocal = true))
            }
            if (saved?.audioDeleted != false) {
                target.delete()
                return@exclusive false
            }
            if (Playback.loadedCall != call.id) cached.delete()
            true
        }
        if (!ok) throw DriveError(DriveError.Kind.OTHER, context.getString(R.string.drive_error_save))
        FolderMoves.settle(context, call.id)
    }
}
