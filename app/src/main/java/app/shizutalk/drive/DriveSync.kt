package app.shizutalk.drive

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import app.shizutalk.BuildConfig
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.DriveCopy
import app.shizutalk.data.Folder
import app.shizutalk.data.FolderMoves
import app.shizutalk.data.Recordings
import app.shizutalk.data.Transcript
import app.shizutalk.player.Playback
import app.shizutalk.ui.formatDateTime
import app.shizutalk.work.Notifications
import app.shizutalk.work.shownText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

object DriveSync {
    private const val JOB_AUTO = 7401
    internal const val JOB_NOW = 7402
    private const val JOB_LATER = 7403
    private const val LATENCY_MS = 30_000L
    private const val LATER_MS = SyncRules.SETTLE_MS + 60_000L

    data class Status(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val current: Float = 0f) {
        val fraction: Float get() = if (total <= 0) 0f else ((done + current) / total).coerceIn(0f, 1f)
    }

    data class RestoreState(val done: Int, val total: Int, val restored: Int = 0, val failed: Int = 0, val finished: Boolean = false)

    class Offer(val items: List<SyncRules.Restorable>, internal val client: DriveClient)

    enum class Waiting { WIFI, NETWORK, CHARGING, SOON }

    data class Request(val calls: Int, val waiting: Waiting?)

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status
    private val _restore = MutableStateFlow<RestoreState?>(null)
    val restore: StateFlow<RestoreState?> = _restore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val checking = AtomicBoolean(false)
    @Volatile private var dirty = false
    @Volatile private var restart = false
    @Volatile private var running = false
    @Volatile private var runningNeeds: JobRules.Needs? = null
    private val gate = Any()
    private lateinit var app: Context
    @Volatile private var fakeClient: DriveClient? = null
    internal var testClient: DriveClient?
        get() = if (BuildConfig.DEBUG) fakeClient else null
        set(v) { if (BuildConfig.DEBUG) fakeClient = v }
    private val ownWrite = ThreadLocal<Boolean>()

    internal fun <T> quietly(block: () -> T): T {
        val outer = ownWrite.get() == true
        ownWrite.set(true)
        try {
            return block()
        } finally {
            if (!outer) ownWrite.remove()
        }
    }

    fun install(context: Context) {
        app = context.applicationContext
        DriveFetch.init(app)
        CallStore.onChange = ::changed
        if (DrivePrefs.get(app).active) scope.launch { schedule(app, now = false, replace = false) }
    }

    private fun changed(id: String) {
        if (!::app.isInitialized || ownWrite.get() == true) return
        val prefs = DrivePrefs.get(app)
        if (!prefs.active || prefs.needsReconnect) return
        if (_status.value.running) {
            dirty = true
            return
        }
        if (CallStore.get(id)?.inProgress == true) return
        if (!checking.compareAndSet(false, true)) return
        scope.launch {
            try {
                schedule(app, now = false, replace = false)
            } finally {
                checking.set(false)
            }
        }
    }

    private fun jobs(context: Context): JobScheduler? = context.getSystemService(JobScheduler::class.java)

    private fun needs(prefs: DrivePrefs) = JobRules.Needs(wifi = prefs.wifiOnly, charging = prefs.chargingOnly)

    private fun needsOf(info: JobInfo) = JobRules.Needs(
        wifi = info.requiredNetwork?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true,
        charging = info.isRequireCharging,
    )

    private fun jobInfo(context: Context, id: Int, spec: JobRules.Spec): JobInfo {
        val builder = JobInfo.Builder(id, ComponentName(context, DriveJob::class.java))
            .setRequiredNetworkType(if (spec.needs.wifi) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            .setRequiresCharging(spec.needs.charging)
            .setPersisted(spec.persisted)
            .setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
        if (spec.latencyMs > 0) builder.setMinimumLatency(spec.latencyMs)
        return builder.build()
    }

    fun schedule(context: Context, now: Boolean, replace: Boolean, latency: Long = LATENCY_MS) {
        val js = jobs(context) ?: return
        val prefs = DrivePrefs.get(context)
        if (!prefs.active) return
        val id = if (now) JOB_NOW else JOB_AUTO
        if (!replace && js.getPendingJob(id) != null) return
        val spec = JobRules.spec(if (now) JobRules.Kind.NOW else JobRules.Kind.AUTO, needs(prefs), latency)
        runCatching { js.schedule(jobInfo(context, id, spec)) }
    }

    private fun scheduleLater(context: Context, at: Long) {
        val js = jobs(context) ?: return
        val prefs = DrivePrefs.get(context)
        if (!prefs.active) return
        val spec = JobRules.spec(JobRules.Kind.LATER, needs(prefs), (at - System.currentTimeMillis()).coerceAtLeast(LATENCY_MS))
        runCatching { js.schedule(jobInfo(context, JOB_LATER, spec)) }
    }

    fun settingsChanged(context: Context) {
        val prefs = DrivePrefs.get(context)
        val change = synchronized(gate) {
            JobRules.change(prefs.active, running, runningNeeds, needs(prefs)).also { if (it == JobRules.Change.RESTART) restart = true }
        }
        when (change) {
            JobRules.Change.CANCEL -> cancel(context)
            JobRules.Change.RESCHEDULE -> reschedule(context, LATENCY_MS)
            JobRules.Change.KEEP, JobRules.Change.RESTART -> Unit
        }
    }

    private fun reschedule(context: Context, latency: Long) {
        val js = jobs(context) ?: return
        val nowPending = js.getPendingJob(JOB_NOW) != null
        js.cancel(JOB_LATER)
        schedule(context, now = false, replace = true, latency = latency)
        if (nowPending) schedule(context, now = true, replace = true)
    }

    fun backUpNow(context: Context) {
        if (_status.value.running) return
        schedule(context, now = true, replace = false)
    }

    fun backUpCalls(context: Context, ids: Collection<String>): Request {
        val prefs = DrivePrefs.get(context)
        if (!prefs.active) return Request(0, null)
        val marked = ids.count { id -> quietly { CallStore.update(id, SyncRules::requested) }?.drive?.requested == true }
        if (marked == 0) return Request(0, null)
        if (_status.value.running) dirty = true else schedule(context, now = true, replace = false)
        return Request(marked, blockedNow(context, prefs))
    }

    private fun blockedNow(context: Context, prefs: DrivePrefs): Waiting? {
        val net = context.getSystemService(ConnectivityManager::class.java)
        val caps = runCatching { net?.activeNetwork?.let(net::getNetworkCapabilities) }.getOrNull()
        val charging = context.getSystemService(BatteryManager::class.java)?.isCharging == true
        return JobRules.blocked(
            needs(prefs),
            online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true,
            charging = charging,
        )
    }

    fun cancel(context: Context) {
        jobs(context)?.let {
            it.cancel(JOB_AUTO)
            it.cancel(JOB_NOW)
            it.cancel(JOB_LATER)
        }
    }

    fun waiting(context: Context): Waiting? {
        val js = jobs(context) ?: return null
        val id = when {
            js.getPendingJob(JOB_NOW) != null -> JOB_NOW
            js.getPendingJob(JOB_AUTO) != null -> JOB_AUTO
            js.getPendingJob(JOB_LATER) != null -> JOB_LATER
            else -> return null
        }
        val reason = runCatching { js.getPendingJobReason(id) }.getOrDefault(JobScheduler.PENDING_JOB_REASON_UNDEFINED)
        return JobRules.waiting(reason, DrivePrefs.get(context).wifiOnly)
    }

    suspend fun runJob(context: Context, jobId: Int? = null, stopped: () -> Boolean): Boolean = mutex.withLock {
        val prefs = DrivePrefs.get(context)
        if (!prefs.active) return@withLock false
        val manual = jobId == JOB_NOW
        val needs = jobId?.let { id -> jobs(context)?.let { js -> runCatching { js.getPendingJob(id) }.getOrNull() } }?.let(::needsOf)
        synchronized(gate) {
            runningNeeds = needs
            running = true
            restart = false
        }
        _status.value = Status(running = true)
        val halt = { stopped() || restart }
        try {
            var result: DriveBackup.Result
            do {
                dirty = false
                result = pass(context, prefs, manual, halt)
            } while (dirty && !halt())
            val now = System.currentTimeMillis()
            prefs.needsReconnect = false
            prefs.full = false
            prefs.lastBackup = now
            prefs.lastError = if (result.failed > 0) result.error?.let { message(context, it) } else null
            Notifications.cancelDrive(context)
            val later = listOfNotNull(if (result.deferred) now + LATER_MS else null, result.retryAt).minOrNull()
            if (later != null) scheduleLater(context, later)
            dirty
        } catch (e: Stopped) {
            true
        } catch (e: DriveError) {
            when (e.kind) {
                DriveError.Kind.AUTH -> {
                    prefs.needsReconnect = true
                    prefs.lastError = null
                    Notifications.driveReconnect(context)
                    false
                }
                DriveError.Kind.FULL -> {
                    prefs.needsReconnect = false
                    prefs.full = true
                    prefs.lastError = message(context, e)
                    Notifications.driveFull(context)
                    false
                }
                else -> {
                    prefs.lastError = message(context, e)
                    true
                }
            }
        } catch (e: IOException) {
            prefs.lastError = e.shownText(context)
            true
        } finally {
            val again = synchronized(gate) {
                running = false
                runningNeeds = null
                restart.also { restart = false }
            }
            _status.value = Status()
            if (again) {
                if (prefs.active) reschedule(context, 0L) else cancel(context)
            }
        }
    }

    private fun pass(context: Context, prefs: DrivePrefs, manual: Boolean, stopped: () -> Boolean): DriveBackup.Result {
        val client = testClient ?: DriveRest(GoogleTokens(context, prefs.account), stopped)
        if (prefs.account == null) runCatching { client.user() }.getOrNull()?.let { prefs.account = it }
        val backup = DriveBackup(client, CallStoreHost(context), stopped)
        val folder = backup.folder(prefs.folderId) ?: throw DriveError(DriveError.Kind.TRANSIENT, "no folder")
        prefs.folderId = folder
        return backup.run(folder, prefs.options, manual) { p -> _status.value = Status(true, p.done, p.total, p.current) }
    }

    fun message(context: Context, e: Throwable): String = when {
        e is DriveError && e.kind == DriveError.Kind.FULL -> context.getString(R.string.drive_error_full)
        e is DriveError && e.kind == DriveError.Kind.AUTH -> context.getString(R.string.drive_error_auth)
        e is DriveError && e.kind == DriveError.Kind.NOT_FOUND -> context.getString(R.string.drive_error_missing)
        e is DriveError && e.cause != null -> e.cause!!.shownText(context)
        else -> e.shownText(context)
    }

    suspend fun authorize(context: Context, account: String?): DriveAuth.Result = withContext(Dispatchers.IO) {
        testClient?.let { return@withContext DriveAuth.Result.Granted("test", it.user()) }
        DriveAuth.authorize(context.applicationContext, account)
    }

    suspend fun connect(context: Context, granted: DriveAuth.Result.Granted): Offer = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val prefs = DrivePrefs.get(app)
        val client = testClient ?: DriveRest(GoogleTokens(app, granted.email ?: prefs.account, granted.token))
        val email = granted.email ?: runCatching { client.user() }.getOrNull() ?: prefs.account
        if (email != null && prefs.refsAccount != null && prefs.refsAccount != email) forgetUploads()
        if (email != null) prefs.refsAccount = email
        prefs.markConnected(email)
        Notifications.cancelDrive(app)
        val items = runCatching { scan(app, client) }.getOrDefault(emptyList())
        schedule(app, now = false, replace = false)
        Offer(items, client)
    }

    suspend fun offer(context: Context, granted: DriveAuth.Result.Granted): Offer = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val prefs = DrivePrefs.get(app)
        val client = testClient ?: DriveRest(GoogleTokens(app, granted.email ?: prefs.account, granted.token))
        Offer(scan(app, client), client)
    }

    internal fun scan(context: Context, client: DriveClient): List<SyncRules.Restorable> {
        val prefs = DrivePrefs.get(context)
        val backup = DriveBackup(client, CallStoreHost(context))
        val folder = backup.folder(prefs.folderId, create = false) ?: return emptyList()
        prefs.folderId = folder
        return backup.scan(folder)
    }

    fun restore(context: Context, offer: Offer) {
        if (_restore.value?.finished == false || offer.items.isEmpty()) return
        val app = context.applicationContext
        _restore.value = RestoreState(0, offer.items.size)
        scope.launch {
            val result = runCatching {
                DriveBackup(offer.client, CallStoreHost(app)).restore(offer.items) { i ->
                    _restore.value = RestoreState(i, offer.items.size)
                }
            }.getOrElse { DriveBackup.Restored(0, offer.items.size) }
            result.toPhone.forEach { id -> CallStore.get(id)?.let { DriveFetch.start(app, it, toPhone = true) } }
            _restore.value = RestoreState(offer.items.size, offer.items.size, result.restored, result.failed, finished = true)
            if (DrivePrefs.get(app).active) schedule(app, now = false, replace = false)
        }
    }

    fun dismissRestore() {
        if (_restore.value?.finished == true) _restore.value = null
    }

    suspend fun disconnect(context: Context): Boolean {
        val app = context.applicationContext
        val prefs = DrivePrefs.get(app)
        cancel(app)
        val revoked = DriveAuth.revoke(app, prefs.account)
        prefs.disconnect()
        DriveFetch.clear(app)
        Notifications.cancelDrive(app)
        return revoked
    }

    private fun forgetUploads() {
        (CallStore.calls.value + CallStore.bin.value).filter { it.drive != null && !it.audioDeleted }.forEach { call ->
            CallStore.update(call.id) { c ->
                val kept = c.drive?.let { DriveCopy(keepLocal = it.keepLocal, requested = it.requested) }?.takeIf { it != DriveCopy() }
                if (c.audioDeleted) c else c.copy(drive = kept)
            }
        }
    }

    suspend fun removeFromPhone(context: Context, ids: List<String>): Int {
        val app = context.applicationContext
        ids.forEach { Playback.stop(app, it) }
        return scope.async {
            val backup = client(app)?.let { DriveBackup(it, CallStoreHost(app)) } ?: return@async 0
            ids.count { id -> runCatching { backup.removeCopy(id) }.getOrDefault(false) }
        }.await()
    }

    fun client(context: Context): DriveClient? {
        val prefs = DrivePrefs.get(context)
        if (!prefs.connected) return null
        return testClient ?: DriveRest(GoogleTokens(context.applicationContext, prefs.account))
    }
}

class CallStoreHost(private val context: Context) : SyncHost {
    override fun calls(): List<CallRecord> = CallStore.calls.value
    override fun get(id: String): CallRecord? = CallStore.get(id)
    override fun allIds(): Set<String> = (CallStore.calls.value + CallStore.bin.value).map { it.id }.toSet()
    override fun transcript(id: String): Transcript? = CallStore.transcript(id)
    override fun folders(): List<Folder> = CallStore.folders.value
    override fun ensureFolder(id: String, name: String, icon: String?): String = CallStore.ensureFolder(id, name, icon)
    override fun localSize(call: CallRecord): Long = if (call.audioDeleted) 0L else runCatching { Recordings.size(context, call) }.getOrDefault(0L)
    override fun openLocal(call: CallRecord): LocalAudio? =
        if (call.audioDeleted) null else Recordings.local(context, call)?.let { local -> LocalAudio(local.file) { local.release() } }
    override fun mime(call: CallRecord): String = Recordings.mime(call)
    override fun update(id: String, change: (CallRecord) -> CallRecord): CallRecord? = DriveSync.quietly { CallStore.update(id, change) }
    override fun add(record: CallRecord, transcript: Transcript?): Boolean = DriveSync.quietly { CallStore.add(record, transcript) }
    override fun busy(id: String): Boolean = Playback.loadedCall == id
    override fun now(): Long = System.currentTimeMillis()

    override fun words(): CallText.Words = callTextWords(context)

    override fun removeLocal(id: String, expectedBytes: Long): Boolean = FolderMoves.exclusive {
        val call = CallStore.get(id) ?: return@exclusive false
        val copy = call.drive ?: return@exclusive false
        val ok = !call.audioDeleted && copy.audioId != null && copy.audioMd5 != null && !copy.keepLocal && copy.audioFile == call.audioFile &&
            copy.audioBytes == expectedBytes && Playback.loadedCall != id && Recordings.size(context, call) == expectedBytes
        if (ok) DriveSync.quietly { CallStore.deleteAudio(id) }
        ok
    }
}

fun callTextWords(context: Context): CallText.Words = CallText.Words(
    me = context.getString(R.string.speaker_me),
    them = context.getString(R.string.speaker_them),
    incoming = context.getString(R.string.direction_incoming),
    outgoing = context.getString(R.string.direction_outgoing),
    call = context.getString(R.string.direction_unknown),
    imported = context.getString(R.string.import_label),
    summary = context.getString(R.string.summary_title),
    transcript = context.getString(R.string.transcript_title),
    date = { formatDateTime(context, it) },
    duration = { context.getString(R.string.drive_text_duration, it) },
    category = { context.getString(R.string.drive_text_category, it) },
)
