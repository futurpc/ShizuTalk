package app.shizutalk.work

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import app.shizutalk.R
import app.shizutalk.calls.PhoneStateReceiver
import app.shizutalk.calls.Recorder
import app.shizutalk.data.CallRecord
import app.shizutalk.security.AppLock
import app.shizutalk.data.CallStore
import app.shizutalk.data.Direction
import app.shizutalk.data.JobState
import app.shizutalk.data.FolderMoves
import app.shizutalk.data.Recordings
import app.shizutalk.data.Retention
import app.shizutalk.data.Settings
import app.shizutalk.data.Transcript
import app.shizutalk.data.TranscriptEdits
import app.shizutalk.drive.DriveFetch
import app.shizutalk.drive.DriveSync
import app.shizutalk.search.AiSearch
import app.shizutalk.search.SearchModel
import app.shizutalk.summary.LocalModel
import app.shizutalk.summary.ModelFile
import app.shizutalk.summary.SummaryEngine
import app.shizutalk.summary.SummaryModel
import app.shizutalk.summary.Summarizer
import app.shizutalk.summary.SummaryPrompt
import app.shizutalk.summary.NanoLimitException
import app.shizutalk.summary.NanoLimits
import kotlinx.coroutines.CancellationException
import app.shizutalk.transcription.Resume
import app.shizutalk.transcription.Speech
import app.shizutalk.transcription.SpeechGate
import app.shizutalk.transcription.LanguageDetector
import app.shizutalk.transcription.SpeechPack
import app.shizutalk.ui.packMissingText
import app.shizutalk.ui.packTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class CallService : Service() {
    companion object {
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val ACTION_PROCESS = "process"
        private const val ACTION_DOWNLOAD = "download"
        private const val EXTRA_DIRECTION = "direction"
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_ID = "id"
        private const val EXTRA_TRANSCRIBE = "transcribe"
        private const val EXTRA_SUMMARIZE = "summarize"
        private const val EXTRA_PACK = "pack"
        private const val ACTION_HEADLINES = "headlines"
        private const val EXTRA_IDS = "ids"
        private const val EXTRA_DISCARDABLE = "discardable"
        private const val EXTRA_APP_CALL = "appCall"
        private const val EXTRA_WAIT = "wait"
        private const val EXTRA_LOOKUP = "lookup"
        private const val EXTRA_TOKEN = "token"
        private const val EXTRA_WAITING = "waiting"
        private const val TAG = "ShizuTalkService"
        private const val AWAKE_MS = 3_600_000L
        private val inHand = ConcurrentHashMap<String, Int>()

        fun handles(id: String): Boolean = inHand.containsKey(id)

        private fun waiting(): List<CallRecord> = CallStore.calls.value.filter { it.transcript == JobState.QUEUED && !handles(it.id) }

        fun resumeWaiting(context: Context) = waiting().forEach {
            send(
                context,
                Intent(ACTION_PROCESS).putExtra(EXTRA_ID, it.id).putExtra(EXTRA_TRANSCRIBE, true)
                    .putExtra(EXTRA_SUMMARIZE, it.summaryState == JobState.QUEUED).putExtra(EXTRA_WAITING, true),
            )
        }

        fun startIntent(context: Context, direction: Direction, number: String?, discardable: Boolean = false): Intent =
            Intent(context, CallService::class.java).setAction(ACTION_START).putExtra(EXTRA_DIRECTION, direction.name).putExtra(EXTRA_NUMBER, number)
                .putExtra(EXTRA_DISCARDABLE, discardable)

        fun startRecording(context: Context, direction: Direction, number: String?, discardable: Boolean = false, appCall: Boolean = false) =
            context.startForegroundService(startIntent(context, direction, number, discardable).putExtra(EXTRA_APP_CALL, appCall))

        fun stopRecording(context: Context) = send(context, Intent(ACTION_STOP))

        private const val ACTION_DECIDE = "decide"

        fun decideLater(context: Context, direction: Direction, decision: PhoneStateReceiver.Pending) = send(
            context,
            Intent(ACTION_DECIDE).putExtra(EXTRA_DIRECTION, direction.name).putExtra(EXTRA_WAIT, decision.waitMs)
                .putExtra(EXTRA_LOOKUP, decision.lookUp).putExtra(EXTRA_DISCARDABLE, decision.discardable).putExtra(EXTRA_TOKEN, decision.token),
        )

        fun process(context: Context, id: String, transcribe: Boolean, summarize: Boolean, pack: SpeechPack? = null) = send(
            context,
            Intent(ACTION_PROCESS).putExtra(EXTRA_ID, id).putExtra(EXTRA_TRANSCRIBE, transcribe).putExtra(EXTRA_SUMMARIZE, summarize).putExtra(EXTRA_PACK, pack?.id),
        )

        fun transcribe(context: Context, calls: List<Pair<String, SpeechPack>>) {
            val settings = Settings.get(context)
            settings.usePacks(calls.map { it.second.id })
            calls.forEach { (id, pack) -> process(context, id, transcribe = true, summarize = settings.autoSummarize, pack = pack) }
        }

        fun headlines(context: Context, ids: List<String>) {
            if (ids.isNotEmpty()) send(context, Intent(ACTION_HEADLINES).putExtra(EXTRA_IDS, ids.toTypedArray()))
        }

        fun transcribeMissed(context: Context) {
            val settings = Settings.get(context)
            if (!settings.autoTranscribe || !Speech.isInstalled(context, Speech.pack(context))) return
            val since = Speech.missedSince(System.currentTimeMillis(), settings.packLostAt)
            CallStore.calls.value
                .filter { !it.inProgress && !it.audioDeleted && it.transcript == JobState.NONE && it.durationMs > 0 && (it.imported || it.endedAt > since) }
                .forEach { process(context, it.id, transcribe = true, summarize = settings.autoSummarize) }
            settings.packLostAt = 0L
        }

        fun replaceLostPack(context: Context) {
            val settings = Settings.get(context)
            val pack = Speech.pack(context)
            if (settings.packLostAt == 0L || !settings.autoTranscribe || Speech.isInstalled(context, pack)) return
            val net = context.getSystemService(ConnectivityManager::class.java)
            val caps = runCatching { net?.activeNetwork?.let(net::getNetworkCapabilities) }.getOrNull()
            if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true) download(context, pack)
        }

        fun download(context: Context, pack: SpeechPack) = send(context, Intent(ACTION_DOWNLOAD).putExtra(EXTRA_PACK, pack.id))

        private const val EXTRA_MODEL = "model"
        private const val ACTION_DOWNLOAD_MODEL = "download-model"

        fun downloadModel(context: Context, model: ModelFile) = send(context, Intent(ACTION_DOWNLOAD_MODEL).putExtra(EXTRA_MODEL, model.id))

        fun cancelModelDownload(model: ModelFile) {
            LocalModel.cancelDownload(model)
            Jobs.clear(model.jobKey)
        }

        private fun modelById(id: String?): ModelFile? = SummaryModel.byId(id) ?: SearchModel.takeIf { it.id == id }

        private fun send(context: Context, intent: Intent) {
            context.startForegroundService(intent.setClass(context, CallService::class.java))
        }
    }

    private sealed interface Work {
        data class Process(val id: String, val transcribe: Boolean, val summarize: Boolean, val language: String? = null) : Work
        data class Download(val pack: SpeechPack) : Work
        data class DownloadModel(val model: ModelFile) : Work
        data class Headlines(val ids: List<String>) : Work
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<Work>(Channel.UNLIMITED)
    private val downloads = Channel<Work>(Channel.UNLIMITED)
    private val main = Handler(Looper.getMainLooper())
    private val awake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ShizuTalk:work").apply { setReferenceCounted(false) }
    }
    private var lastStart = 0
    @Volatile private var processing = false
    private val load = ServiceLoad()
    private val summaries = ConcurrentHashMap.newKeySet<String>()
    private val headlineIds = ConcurrentHashMap.newKeySet<String>()
    private val recording: Boolean get() = load.recording(Settings.get(this).activeCallId)
    @Volatile private var status: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        CallStore.init(this)
        scope.launch { for (work in queue) run(work) }
        scope.launch { for (work in downloads) run(work) }
    }

    private suspend fun run(work: Work) {
        awake.acquire(AWAKE_MS)
        try {
            when (work) {
                is Work.Process -> inTurn { runProcess(work) }
                is Work.Headlines -> inTurn { runHeadlines(work.ids) }
                is Work.Download -> runDownload(work.pack)
                is Work.DownloadModel -> runModelDownload(work.model)
            }
        } catch (t: Throwable) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "work failed: $work", t)
        } finally {
            if (work is Work.Process) inHand.computeIfPresent(work.id) { _, n -> if (n > 1) n - 1 else null }
            load.workEnds()
            stopIfIdle()
        }
    }

    private suspend fun inTurn(block: suspend () -> Unit) {
        processing = true
        try {
            ModelTurn.take(block)
        } finally {
            processing = false
        }
    }

    private fun workBegins() {
        load.workBegins()
        awake.acquire(AWAKE_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val action = intent?.action
        if (action == ACTION_START) load.startBegins()
        if (action == ACTION_STOP) workBegins()
        goForeground(
            when (action) {
                ACTION_START -> getString(R.string.notif_recording)
                ACTION_STOP -> getString(R.string.notif_saving)
                else -> status.ifEmpty { getString(R.string.notif_working) }
            },
            stop = action == ACTION_START,
        )
        when (action) {
            ACTION_START -> {
                Notifications.cancelOffer(this)
                val direction = runCatching { Direction.valueOf(intent.getStringExtra(EXTRA_DIRECTION)!!) }.getOrDefault(Direction.UNKNOWN)
                val number = intent.getStringExtra(EXTRA_NUMBER)
                val discardable = intent.getBooleanExtra(EXTRA_DISCARDABLE, false)
                val appCall = intent.getBooleanExtra(EXTRA_APP_CALL, false)
                scope.launch {
                    val error = try {
                        Recorder.start(this@CallService, direction, number, discardable, appCall)
                    } finally {
                        load.startEnds()
                    }
                    if (error != null) Notifications.problem(this@CallService, getString(R.string.problem_not_recorded), error)
                    stopIfIdle()
                }
            }
            ACTION_DECIDE -> {
                val direction = runCatching { Direction.valueOf(intent.getStringExtra(EXTRA_DIRECTION)!!) }.getOrDefault(Direction.OUTGOING)
                val decision = PhoneStateReceiver.Pending(
                    waitMs = intent.getLongExtra(EXTRA_WAIT, PhoneStateReceiver.NUMBER_WAIT_MS),
                    lookUp = intent.getBooleanExtra(EXTRA_LOOKUP, false),
                    discardable = intent.getBooleanExtra(EXTRA_DISCARDABLE, false),
                    token = intent.getLongExtra(EXTRA_TOKEN, -1L),
                )
                workBegins()
                scope.launch {
                    try {
                        PhoneStateReceiver.decideWithoutNumber(this@CallService, direction, decision)
                    } finally {
                        load.workEnds()
                        stopIfIdle()
                    }
                }
            }
            ACTION_STOP -> scope.launch {
                try {
                    val captured = Recorder.stopCapture(this@CallService)
                    if (captured != null && !recording) showRaw(getString(R.string.notif_saving), null)
                    val record = captured?.let { Recorder.toChosenFormat(this@CallService, it) }
                    runCatching { Retention.sweep(this@CallService) }
                    if (record != null) {
                        val settings = Settings.get(this@CallService)
                        val pack = Speech.pack(this@CallService, record)
                        if (settings.autoTranscribe && Speech.isInstalled(this@CallService, pack)) {
                            enqueue(Work.Process(record.id, transcribe = true, summarize = settings.autoSummarize))
                        } else {
                            val saved = getString(R.string.result_saved)
                            val text = if (settings.autoTranscribe) saved + "\n" + packMissingText(this@CallService, pack) else saved
                            Notifications.result(this@CallService, record.id, record.title, text, Notifications.Result.SAVED)
                            FolderMoves.settle(this@CallService, record.id)
                        }
                    }
                    waiting().forEach { enqueue(Work.Process(it.id, transcribe = true, summarize = it.summaryState == JobState.QUEUED)) }
                } finally {
                    load.workEnds()
                    stopIfIdle()
                }
            }
            ACTION_PROCESS -> {
                val id = intent.getStringExtra(EXTRA_ID)
                val transcribe = intent.getBooleanExtra(EXTRA_TRANSCRIBE, true)
                val summarize = intent.getBooleanExtra(EXTRA_SUMMARIZE, false)
                val stale = id != null && intent.getBooleanExtra(EXTRA_WAITING, false) && (handles(id) || CallStore.get(id)?.transcript != JobState.QUEUED)
                if (id != null && !stale && (transcribe || id !in summaries)) {
                    enqueue(Work.Process(id, transcribe, summarize, intent.getStringExtra(EXTRA_PACK)))
                } else {
                    stopIfIdle()
                }
            }
            ACTION_HEADLINES -> {
                val ids = intent.getStringArrayExtra(EXTRA_IDS).orEmpty().filter { it !in summaries && headlineIds.add(it) }
                if (ids.isNotEmpty()) enqueue(Work.Headlines(ids)) else stopIfIdle()
            }
            ACTION_DOWNLOAD_MODEL -> {
                val model = modelById(intent.getStringExtra(EXTRA_MODEL))
                if (model != null && !Jobs.running.value.containsKey(model.jobKey)) {
                    LocalModel.allowDownload(model)
                    enqueue(Work.DownloadModel(model))
                } else {
                    stopIfIdle()
                }
            }
            ACTION_DOWNLOAD -> {
                val pack = SpeechPack.byId(intent.getStringExtra(EXTRA_PACK) ?: "")
                if (pack != null && !Jobs.running.value.containsKey(pack.jobKey())) enqueue(Work.Download(pack)) else stopIfIdle()
            }
            else -> stopIfIdle()
        }
        return START_NOT_STICKY
    }

    private fun enqueue(work: Work) {
        workBegins()
        when (work) {
            is Work.Process -> {
                inHand.merge(work.id, 1, Int::plus)
                if (work.transcribe) CallStore.update(work.id) { it.copy(transcript = JobState.QUEUED, askedLanguage = work.language ?: it.askedLanguage) }
                if (work.summarize) {
                    summaries.add(work.id)
                    CallStore.update(work.id) { it.copy(summaryState = JobState.QUEUED) }
                }
            }
            is Work.Download -> Jobs.set(work.pack.jobKey(), getString(R.string.job_waiting), null)
            is Work.DownloadModel -> Jobs.set(work.model.jobKey, getString(R.string.job_waiting), null)
            is Work.Headlines -> Unit
        }
        (if (work is Work.Download || work is Work.DownloadModel) downloads else queue).trySend(work)
    }

    private suspend fun runProcess(work: Work.Process) {
        try {
            process(work)
        } finally {
            if (work.summarize) summaries.remove(work.id)
        }
    }

    private suspend fun transcribe(record: CallRecord, audio: File, pack: SpeechPack): Transcript {
        var failures = 0
        while (true) {
            try {
                return withContext(Dispatchers.IO) {
                    Speech.transcribe(this@CallService, record, audio, pack, { f ->
                        show(getString(R.string.notif_transcribing, record.title), f, record.id)
                    }, { false })
                }
            } catch (t: Throwable) {
                val wait = Resume.jobWaitMs(++failures, t) ?: throw t
                Log.w(TAG, "transcribing ${record.id} failed, trying again in $wait ms", t)
                delay(wait)
            }
        }
    }

    private suspend fun driveAudio(record: CallRecord): Recordings.Local? {
        if (DriveFetch.cached(record) == null) show(getString(R.string.notif_transcribing, record.title), null, record.id)
        return DriveFetch.borrow(this, record) { Recordings.tempCopy(this, record, it) }
    }

    private suspend fun process(work: Work.Process) {
        val record = CallStore.get(work.id) ?: return
        val readAt = System.currentTimeMillis()
        var transcript = CallStore.transcript(record.id)
        var kept = false
        var news: String? = null
        if (work.transcribe) {
            val asked = work.language ?: record.askedLanguage
            val pack = Speech.pack(this, record, asked)
            if (!Speech.isInstalled(this, pack)) {
                CallStore.update(record.id) { it.copy(transcript = JobState.FAILED, transcriptError = packMissingText(this, pack)) }
            } else {
                CallStore.update(record.id) { it.copy(transcript = JobState.RUNNING, transcriptError = null) }
                show(getString(R.string.notif_transcribing, record.title), 0f, record.id)
                var audio: Recordings.Local? = null
                try {
                    audio = withContext(Dispatchers.IO) { if (record.onlyInDrive) driveAudio(record) else Recordings.local(this@CallService, record) }
                    if (audio == null) error(getString(R.string.storage_audio_unreadable))
                    val heard = if (asked != null || Speech.contactPack(this, record) != null) null else withContext(Dispatchers.IO) {
                        LanguageDetector.detect(this@CallService, audio.file, record.durationMs, Speech.detectable(this@CallService))
                    }
                    val used = heard?.pack ?: pack
                    val made = transcribe(record, audio.file, used).copy(detected = heard?.sure)
                    val before = transcript
                    if (TranscriptEdits.keeps(before, made)) {
                        val why = getString(R.string.transcript_kept, packTitle(this, used))
                        kept = true
                        news = why
                        CallStore.update(record.id) { TranscriptEdits.kept(it, why) }
                    } else {
                        transcript = made
                        CallStore.saveTranscript(record.id, made)
                        CallStore.update(record.id) { TranscriptEdits.transcribed(it, before, made) }
                        if (before == null) CallStore.fileByWords(record.id, made)
                        news = getString(R.string.result_transcribed)
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "transcribing ${record.id} failed", t)
                    CallStore.update(record.id) { it.copy(transcript = JobState.FAILED, transcriptError = DriveSync.message(this@CallService, t)) }
                } finally {
                    audio?.release()
                    Jobs.clear(record.id)
                    Speech.release()
                }
            }
            FolderMoves.settle(this, record.id)
        }
        var summary: String? = null
        var summaryWaits = false
        if (work.summarize && !kept) {
            val t = transcript
            if (t == null || t.segments.isEmpty()) {
                CallStore.update(record.id) {
                    it.copy(summaryState = JobState.FAILED, summaryError = getString(if (t == null) R.string.error_no_transcript else R.string.error_empty_transcript))
                }
            } else if (!SpeechGate.summarizable(t)) {
                CallStore.update(record.id) { it.copy(summaryState = JobState.FAILED, summaryError = getString(R.string.summary_too_little)) }
            } else if (SummaryEngine.local(this)) {
                if (LocalModel.inUse(this) == null) {
                    CallStore.update(record.id) { it.copy(summaryState = JobState.FAILED, summaryError = getString(R.string.error_no_summary_model)) }
                } else {
                    CallStore.update(record.id) { it.copy(summaryState = JobState.RUNNING, summaryError = null) }
                    show(getString(R.string.notif_summarizing, record.title), null, record.id)
                    try {
                        val result = Summarizer.summarizeLocally(this, t, record.name ?: SummaryPrompt.CALLER, withHeadline = !edited(record.id)) { f ->
                            show(getString(R.string.notif_summarizing, record.title), f, record.id)
                        }
                        summary = result.text
                        saveSummary(record.id, result, readAt)
                    } catch (e: Throwable) {
                        CallStore.update(record.id) { it.copy(summaryState = JobState.FAILED, summaryError = e.shownText(this@CallService)) }
                    } finally {
                        Jobs.clear(record.id)
                    }
                }
            } else if (!Foreground.resumed) {
                summaryWaits = true
                CallStore.update(record.id) { it.copy(summaryState = JobState.QUEUED, summaryError = null) }
            } else if (NanoLimits.waiting()) {
                CallStore.update(record.id) { it.copy(summaryState = JobState.QUEUED, summaryError = null) }
            } else {
                CallStore.update(record.id) { it.copy(summaryState = JobState.RUNNING, summaryError = null) }
                show(getString(R.string.notif_summarizing, record.title), null, record.id)
                try {
                    Summarizer.ensureModel { done, total ->
                        show(getString(R.string.notif_downloading_nano), if (total > 0) done.toFloat() / total else null, record.id)
                    }
                    val result = NanoLimits.paced {
                        Summarizer.summarize(t, record.name ?: SummaryPrompt.CALLER, withHeadline = !edited(record.id)) { f ->
                            show(getString(R.string.notif_summarizing, record.title), f, record.id)
                        }
                    }
                    summary = result.text
                    saveSummary(record.id, result, readAt)
                    val limit = result.limit
                    if (limit != null && !limit.background) NanoLimits.hit(limit) else if (limit == null) NanoLimits.ok()
                } catch (e: Throwable) {
                    val limit = NanoLimits.limitOf(e)
                    when {
                        limit != null && !limit.background && Foreground.resumed -> {
                            NanoLimits.hit(limit)
                            CallStore.update(record.id) { it.copy(summaryState = JobState.QUEUED, summaryError = null) }
                        }
                        limit != null || !Foreground.resumed -> {
                            summaryWaits = true
                            CallStore.update(record.id) { it.copy(summaryState = JobState.QUEUED, summaryError = null) }
                        }
                        else -> CallStore.update(record.id) { it.copy(summaryState = JobState.FAILED, summaryError = e.shownText(this@CallService)) }
                    }
                } finally {
                    Jobs.clear(record.id)
                }
            }
        }
        val firstLine = summary?.lineSequence()?.firstOrNull { it.isNotBlank() }
        when {
            firstLine != null -> Notifications.result(this, record.id, record.title, firstLine, Notifications.Result.SUMMARY)
            summaryWaits -> Notifications.result(this, record.id, record.title, getString(R.string.result_open_for_summary), Notifications.Result.TRANSCRIPT)
            news != null -> Notifications.result(this, record.id, record.title, news, Notifications.Result.TRANSCRIPT)
        }
    }

    private fun edited(id: String) = CallStore.get(id)?.headlineEdited == true

    private fun saveSummary(id: String, result: Summarizer.Summary, readAt: Long) {
        CallStore.update(id) {
            val headline = when {
                it.headlineEdited -> it.headline
                result.headlinePending -> null
                else -> result.headline ?: SummaryPrompt.fallbackHeadline(result.text).orEmpty()
            }
            it.copy(summary = result.text, summaryState = JobState.DONE, summaryAt = readAt, headline = headline)
        }
    }

    private fun saveHeadline(id: String, generated: String?) {
        CallStore.update(id) {
            if (!it.needsHeadline) it else it.copy(headline = generated ?: SummaryPrompt.fallbackHeadline(it.summary.orEmpty()).orEmpty())
        }
    }

    private suspend fun runHeadlines(ids: List<String>) {
        try {
            val todo = ids.mapNotNull { CallStore.get(it) }.filter { it.needsHeadline }
            if (todo.isEmpty()) return
            fun language(id: String) = CallStore.transcript(id)?.language?.let(SummaryPrompt::languageName)
            val nano = Summarizer.availability()
            when {
                !SummaryEngine.local(this, nano) -> if (nano == Summarizer.Availability.AVAILABLE) for (call in todo) {
                    if (!Foreground.resumed || NanoLimits.waiting()) break
                    val generated = try {
                        NanoLimits.paced { Summarizer.headline(call.summary.orEmpty(), language(call.id)) }
                    } catch (e: NanoLimitException) {
                        if (!e.background && Foreground.resumed) NanoLimits.hit(e)
                        break
                    }
                    if (generated == null && !Foreground.resumed) break
                    NanoLimits.ok()
                    saveHeadline(call.id, generated)
                }
                LocalModel.inUse(this) != null -> {
                    try {
                        Summarizer.headlinesLocally(this, todo.map { it.summary.orEmpty() to language(it.id) }) { i, generated ->
                            saveHeadline(todo[i].id, generated)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        todo.forEach { saveHeadline(it.id, null) }
                    }
                }
                else -> todo.forEach { saveHeadline(it.id, null) }
            }
        } finally {
            headlineIds.removeAll(ids.toSet())
        }
    }

    private fun summarizeWaiting() = CallStore.calls.value
        .filter { it.summaryState == JobState.QUEUED && it.transcript == JobState.DONE && it.id !in summaries }
        .forEach { enqueue(Work.Process(it.id, transcribe = false, summarize = true)) }

    private suspend fun runModelDownload(model: ModelFile) {
        val cancelled = { LocalModel.downloadCancelled(model) }
        try {
            withContext(Dispatchers.IO) {
                LocalModel.download(this@CallService, model, { done, total ->
                    val f = if (total > 0) done.toFloat() / total else null
                    awake.acquire(AWAKE_MS)
                    if (!cancelled()) Jobs.set(model.jobKey, getString(R.string.job_downloading), f)
                    if (!processing) showRaw(getString(model.downloadingText), f)
                }, cancelled)
            }
            if (cancelled()) LocalModel.delete(this, model) else if (model == SearchModel) AiSearch.modelReady() else summarizeWaiting()
        } catch (t: Throwable) {
            if (cancelled()) LocalModel.discardPart(this, model) else Notifications.problem(this, getString(model.failedText), t.shownText(this))
        } finally {
            Jobs.clear(model.jobKey)
        }
    }

    private suspend fun runDownload(pack: SpeechPack) {
        val key = pack.jobKey()
        try {
            withContext(Dispatchers.IO) {
                Speech.download(this@CallService, pack, { done, total ->
                    val f = if (total > 0) done.toFloat() / total else null
                    awake.acquire(AWAKE_MS)
                    Jobs.set(key, getString(R.string.job_downloading), f)
                    if (!processing) showRaw(getString(R.string.notif_downloading_pack), f)
                }, { false })
            }
            if (Settings.get(this).packLostAt > 0) transcribeMissed(this)
        } catch (t: Throwable) {
            Notifications.problem(this, getString(R.string.problem_download), t.shownText(this))
        } finally {
            Jobs.clear(key)
        }
    }

    private fun show(text: String, fraction: Float?, key: String) {
        Jobs.set(key, text, fraction)
        showRaw(text, fraction, named = true)
    }

    private fun showRaw(text: String, fraction: Float?, named: Boolean = false) {
        status = text
        goForeground(text, stop = recording, progress = fraction, named = named)
    }

    private fun goForeground(text: String, stop: Boolean, progress: Float? = null, named: Boolean = false) {
        val stopIntent = if (stop) {
            PendingIntent.getService(
                this, 1, Intent(this, CallService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        } else null
        val shown = when {
            recording -> getString(R.string.notif_recording)
            named && AppLock.get(this).enabled -> getString(R.string.notif_working)
            else -> text
        }
        startForeground(
            Notifications.ID_SERVICE,
            Notifications.active(this, shown, if (recording) null else progress, stopIntent),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
    }

    private fun stopIfIdle() {
        main.post(::stopNow)
    }

    private fun stopNow() {
        if (load.pending == 0) awake.release()
        if (load.idle(Settings.get(this).activeCallId) && stopSelfResult(lastStart)) {
            status = ""
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        inHand.clear()
        awake.release()
        super.onDestroy()
    }
}
