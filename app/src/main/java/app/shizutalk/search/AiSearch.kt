package app.shizutalk.search

import android.app.ActivityManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Settings
import app.shizutalk.summary.LocalModel
import app.shizutalk.summary.Summarizer
import app.shizutalk.summary.SummaryEngine
import app.shizutalk.work.CallService
import app.shizutalk.work.Foreground
import app.shizutalk.work.ModelTurn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

enum class Refusal { BUSY, MEMORY, MODEL, STOPPED }

sealed interface Answer {
    data class Found(val hits: List<Hit>) : Answer
    data class Refused(val why: Refusal) : Answer
}

object AiSearch {
    data class Progress(val done: Int, val total: Int) {
        val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    }

    const val RESULTS = 10
    private const val WORDED = 5
    private const val TAG = "ShizuTalkSearch"
    private const val JOB = 7501
    private const val SETTLE_MS = 1_500L
    private const val FALLBACK_MS = 10 * 60_000L
    private const val SAVE_EVERY = 16
    private const val WORTH_SHOWING = 3
    private const val RETRY_MS = 60_000L
    private const val RELOAD_MS = 8_000L
    private const val ASKS = 3
    private const val TRIES = 5
    private const val BUSY_MS = 30 * 60_000L

    private val _installed = MutableStateFlow(false)
    val installed: StateFlow<Boolean> = _installed
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val signals = Channel<Unit>(Channel.CONFLATED)
    private val nudges = Channel<Unit>(Channel.CONFLATED)
    private val running = Mutex()
    private lateinit var app: Context
    @Volatile private var removing = false
    @Volatile private var jobActive = false
    @Volatile private var again = false
    @Volatile private var failedAt = 0L
    @Volatile private var asked: Pair<String, FloatArray>? = null
    private val lengths = ConcurrentHashMap<Long, Int>()
    private val store by lazy { VectorStore(File(app.filesDir, "search-index"), SearchModel.INDEX_VERSION, SearchModel.DIMENSIONS) }
    private val model: File get() = LocalModel.file(app, SearchModel)

    fun install(context: Context) {
        app = context.applicationContext
        _installed.value = LocalModel.isInstalled(app, SearchModel)
        CallStore.onText = { wake() }
        Embedder.onClosed = {
            asked = null
            if (_installed.value) store.forget()
        }
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = free()

            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && !running.isLocked) free()
            }
        })
        scope.launch {
            if (!_installed.value) store.clear()
            for (signal in signals) {
                delay(SETTLE_MS)
                signals.tryReceive()
                if (on()) start()
            }
        }
        scope.launch {
            combine(Settings.get(app).version, ModelTurn.heavy) { _, _ -> busy() || !Settings.get(app).aiSearch }.distinctUntilChanged().collect { rest ->
                _paused.value = rest
                if (rest) {
                    nudges.trySend(Unit)
                    Embedder.release()
                } else {
                    wake()
                }
            }
        }
    }

    private fun free() {
        scope.launch { Embedder.release() }
    }

    private fun on(): Boolean = _installed.value && Settings.get(app).aiSearch

    private fun inCall(): Boolean = Settings.get(app).run { activeCallId != null || lastPhoneState != "IDLE" }

    private fun busy(): Boolean = inCall() || ModelTurn.heavy.value > 0

    private fun memory() = ActivityManager.MemoryInfo().also {
        app.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
    }

    fun wake() {
        if (on()) signals.trySend(Unit)
    }

    fun download() {
        Settings.get(app).aiSearch = true
        CallService.downloadModel(app, SearchModel)
    }

    fun modelReady() {
        Settings.get(app).aiSearchOfferDone = true
        _installed.value = LocalModel.isInstalled(app, SearchModel)
        failedAt = 0
        wake()
    }

    fun remove() {
        removing = true
        nudges.trySend(Unit)
        scope.launch {
            try {
                app.getSystemService(JobScheduler::class.java).cancel(JOB)
                Embedder.release()
                running.withLock {
                    LocalModel.delete(app, SearchModel)
                    store.clear()
                }
            } finally {
                _installed.value = LocalModel.isInstalled(app, SearchModel)
                _progress.value = null
                removing = false
                _version.update { it + 1 }
            }
        }
    }

    fun forget(id: String) {
        if (::app.isInitialized) store.remove(id)
    }

    private fun waiting(): List<CallRecord> = CallStore.calls.value.filter { call ->
        val at = CallStore.transcriptModified(call.id)
        !call.inProgress && at > 0 && store.stamp(call.id)?.covers(at, titleHash(call)) != true
    }

    private fun titleHash(call: CallRecord): Long = Pieces.hash(Pieces.titleOf(call).orEmpty())

    private fun sourceOf(call: CallRecord): Pair<Long, Long> = CallStore.transcriptModified(call.id) to titleHash(call)

    private fun unchanged(id: String, source: Pair<Long, Long>): Boolean =
        CallStore.get(id)?.let { it.deletedAt == null && sourceOf(it) == source } == true

    private fun total(): Int = CallStore.calls.value.count { !it.inProgress && CallStore.transcriptModified(it.id) > 0 }

    private fun show(left: Int, total: Int) {
        _progress.value = Progress((total - left).coerceAtLeast(0), total)
    }

    private fun sweep() = store.ids().forEach { id ->
        if (CallStore.get(id) == null || CallStore.transcriptModified(id) == 0L) store.remove(id)
    }

    private fun start() {
        if (busy() || removing) return
        sweep()
        val left = waiting().size
        if (left == 0) {
            if (!running.isLocked) _progress.value = null
            return
        }
        if (left >= WORTH_SHOWING) show(left, total())
        schedule(if (Foreground.resumed) FALLBACK_MS else 0)
        nudges.trySend(Unit)
        if (running.isLocked) {
            again = true
        } else if (left >= WORTH_SHOWING && PrepareService.start(app)) {
            return
        } else if (Foreground.resumed) {
            scope.launch {
                if (!indexAll { !Foreground.resumed }) schedule(0) else if (!jobActive) app.getSystemService(JobScheduler::class.java).cancel(JOB)
            }
        }
    }

    private fun schedule(delayMs: Long) {
        if (jobActive || !on() || removing) return
        val job = JobInfo.Builder(JOB, ComponentName(app, AiSearchJob::class.java))
            .setRequiresBatteryNotLow(true)
            .setPersisted(true)
            .setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
        if (delayMs > 0) job.setMinimumLatency(delayMs)
        runCatching { app.getSystemService(JobScheduler::class.java).schedule(job.build()) }
    }

    internal suspend fun runService(step: suspend (suspend () -> Boolean) -> Boolean) {
        var stuck = 0
        while (on() && !removing) {
            if (step { indexAll { false } }) {
                if (!jobActive) app.getSystemService(JobScheduler::class.java).cancel(JOB)
                if (nudges.tryReceive().isSuccess) continue
                return
            }
            if (!on() || removing) break
            if (busy()) {
                withTimeoutOrNull(BUSY_MS) {
                    combine(Settings.get(app).version, ModelTurn.heavy, _installed) { _, _, _ -> !on() || !busy() }.first { it }
                } ?: break
            } else {
                if (++stuck > TRIES) break
                withTimeoutOrNull(RETRY_MS) { nudges.receive() }
            }
        }
        schedule(0)
    }

    internal suspend fun runJob(stop: () -> Boolean): Boolean {
        jobActive = true
        try {
            return indexAll(stop)
        } finally {
            jobActive = false
        }
    }

    private suspend fun indexAll(stop: () -> Boolean): Boolean = running.withLock {
        fun allowed() = !stop() && !removing && on() && !busy()
        val tried = HashMap<String, Pair<Long, Long>>()
        try {
            var shown = false
            while (on()) {
                sweep()
                val left = waiting().filter { tried[it.id] != sourceOf(it) }
                if (left.isEmpty()) break
                shown = shown || left.size >= WORTH_SHOWING
                val total = total()
                left.forEachIndexed { i, call ->
                    if (shown) show(left.size - i, total)
                    if (!allowed() || memory().lowMemory) {
                        Embedder.release()
                        return@withLock false
                    }
                    val now = CallStore.get(call.id)?.takeIf { it.deletedAt == null } ?: return@forEachIndexed
                    val source = sourceOf(now)
                    if (!index(now, source, ::allowed)) return@withLock false
                    tried[now.id] = source
                }
            }
            _progress.value = null
            _version.update { it + 1 }
            if (again) wake()
            again = false
            true
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "indexing stopped: ${t.javaClass.simpleName}")
            false
        }
    }

    private suspend fun index(call: CallRecord, source: Pair<Long, Long>, allowed: () -> Boolean): Boolean {
        val id = call.id
        val (at, title) = source
        if (at == 0L) return true
        val pieces = Pieces.of(CallStore.transcript(id)?.segments.orEmpty(), Pieces.titleOf(call))
        val before = store.read(id)
        val made = LinkedHashMap<Long, ByteArray>()
        for (piece in pieces) {
            val i = before?.indexOf(piece.hash) ?: -1
            if (before != null && i >= 0) made[piece.hash] = before.data.copyOfRange(i * before.dimensions, (i + 1) * before.dimensions)
        }
        fun save(complete: Boolean) = store.write(
            id, IndexStamp(at, title, complete),
            CallVectors.of(made.map { it.key to it.value }, SearchModel.DIMENSIONS),
        ) { !removing && CallStore.get(id) != null && CallStore.transcriptModified(id) > 0 }

        var unsaved = 0
        for (piece in pieces) {
            if (piece.hash in made) continue
            if (!unchanged(id, source)) {
                if (unsaved > 0) save(complete = false)
                return true
            }
            var vector: FloatArray? = null
            while (vector == null) {
                if (!allowed() || memory().lowMemory) {
                    if (unsaved > 0) save(complete = false)
                    return false
                }
                vector = Embedder.index(model, piece.input, allowed)
            }
            if (vector.size != SearchModel.DIMENSIONS) continue
            made[piece.hash] = CallVectors.compress(vector)
            if (++unsaved == SAVE_EVERY) {
                save(complete = false)
                unsaved = 0
            }
        }
        save(complete = true)
        return true
    }

    fun canAnswer(query: String): Boolean = on() && !removing && NearRank.asks(query)

    suspend fun closest(query: String, calls: List<CallRecord>, matches: Map<String, Hit> = emptyMap()): Answer = withContext(Dispatchers.IO) {
        val text = query.trim()
        val vector = asked?.takeIf { it.first == text }?.second ?: run {
            refusal()?.let { return@withContext refused(it) }
            val made = try {
                ask(text)
            } catch (e: IOException) {
                failedAt = System.currentTimeMillis()
                return@withContext refused(Refusal.MODEL)
            } ?: return@withContext refused(refusal() ?: Refusal.STOPPED)
            made.also { asked = text to it }
        }
        val near = calls.mapNotNull { call ->
            ensureActive()
            store.read(call.id)?.let { NearRank.best(call.id, it, vector) }
        }
        val byId = calls.associateBy { it.id }
        fun lengthOf(near: Near): Int? = lengths[near.piece] ?: run {
            ensureActive()
            piecesOf(byId.getValue(near.callId)).forEach { lengths[it.hash] = it.text.length }
            lengths[near.piece]
        }
        val worded = NearRank.top(near.filter { it.callId in matches }, WORDED) { lengthOf(it) ?: 0 }.map { it.callId }
        val scored = near.mapTo(HashSet()) { it.callId }
        val first = (worded + calls.map { it.id }.filter { it in matches && it !in scored }).take(WORDED)
        ensureActive()
        val rest = NearRank.top(near.filter { it.callId !in first }, RESULTS - first.size, ::lengthOf)
        Answer.Found(first.map(matches::getValue) + rest.mapNotNull { hit(byId.getValue(it.callId), it.piece) })
    }

    private fun refusal(): Refusal? {
        if (!on() || removing) return Refusal.STOPPED
        if (System.currentTimeMillis() - failedAt < RELOAD_MS) return Refusal.MODEL
        if (Embedder.open) return null
        val memory = memory()
        return SearchRoom.refusal(
            call = inCall(),
            work = ModelTurn.heavy.value > 0,
            summariesHere = LocalModel.inUse(app) != null && SummaryEngine.local(app, Summarizer.known ?: Summarizer.Availability.UNAVAILABLE),
            memory = SearchRoom.Memory(memory.totalMem, memory.availMem, memory.threshold, memory.lowMemory),
        )
    }

    private fun refused(why: Refusal): Answer {
        val memory = memory()
        val settings = Settings.get(app)
        Log.w(TAG, "search refused: $why, free ${memory.availMem shr 20} of ${memory.totalMem shr 20} MB, low at ${memory.threshold shr 20}, recording ${settings.activeCallId != null}, phone ${settings.lastPhoneState}, work ${ModelTurn.heavy.value}")
        return Answer.Refused(why)
    }

    private suspend fun ask(text: String): FloatArray? {
        repeat(ASKS) {
            val vector = Embedder.query(model, text)
            if (vector != null) return vector.takeIf { it.size == SearchModel.DIMENSIONS } ?: throw IOException("The search model gave no answer")
            if (refusal() != null) return null
        }
        return null
    }

    private fun piecesOf(call: CallRecord): List<Piece> = Pieces.of(CallStore.transcript(call.id)?.segments.orEmpty(), Pieces.titleOf(call))

    private fun hit(call: CallRecord, hash: Long): Hit? {
        val piece = piecesOf(call).firstOrNull { it.hash == hash } ?: return null
        return Hit(call.id, FieldKind.TRANSCRIPT, piece.text, emptyList(), piece.startMs)
    }

    internal val index: VectorStore get() = store
}
