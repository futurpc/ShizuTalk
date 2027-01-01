package app.shizutalk.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import app.shizutalk.access.Access
import app.shizutalk.calls.Recorder
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Direction
import app.shizutalk.data.Segment
import app.shizutalk.data.Settings
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import app.shizutalk.shell.CaptureModes
import app.shizutalk.summary.SummaryModel
import app.shizutalk.summary.LocalModel
import app.shizutalk.summary.Summarizer
import app.shizutalk.transcription.SpeechPack
import app.shizutalk.work.CallService
import app.shizutalk.work.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val detached = intent.getBooleanExtra("async", false)
        if (detached) pending.finish()
        CoroutineScope(Dispatchers.Default).launch {
            val out = try {
                handle(context.applicationContext, intent)
            } catch (t: Throwable) {
                "ERROR ${t.javaClass.simpleName}: ${t.message}"
            }
            Log.i(TAG, "${intent.action}: $out")
            File(context.filesDir, "debug").apply { mkdirs() }.resolve("last.txt").writeText("${intent.action}\n$out\n")
            if (!detached) pending.finish()
        }
    }

    private suspend fun handle(context: Context, intent: Intent): String {
        CallStore.init(context)
        val settings = Settings.get(context)
        return when (intent.action) {
            "SET" -> {
                intent.getStringExtra("disclaimer")?.let { settings.disclaimerAccepted = it.toBoolean() }
                intent.getStringExtra("recordMode")?.let { settings.recordMode = app.shizutalk.data.RecordMode.valueOf(it) }
                intent.getStringExtra("auto")?.let { v ->
                    val on = v.split(',').map { it.trim() }.toSet()
                    settings.autoRecord = app.shizutalk.data.AutoRecord(
                        contactsIn = "ci" in on, contactsOut = "co" in on, othersIn = "oi" in on, othersOut = "oo" in on, hiddenIn = "hi" in on,
                    )
                }
                intent.getStringExtra("onboardingDone")?.let { settings.onboardingDone = it.toBoolean() }
                intent.getStringExtra("pinTipSeen")?.let { settings.pinTipSeen = it.toBoolean() }
                intent.getStringExtra("notifyOne")?.let { settings.notifyOnePerCall = it.toBoolean() }
                intent.getStringExtra("notifySaved")?.let { settings.notifySaved = it.toBoolean() }
                intent.getStringExtra("notifyTranscript")?.let { settings.notifyTranscript = it.toBoolean() }
                intent.getStringExtra("notifySummary")?.let { settings.notifySummary = it.toBoolean() }
                intent.getStringExtra("notifyOffer")?.let { settings.notifyOffer = it.toBoolean() }
                intent.getStringExtra("autoTranscribe")?.let { settings.autoTranscribe = it.toBoolean() }
                intent.getStringExtra("autoSummarize")?.let { settings.autoSummarize = it.toBoolean() }
                intent.getStringExtra("pack")?.let { settings.packId = it }
                intent.getStringExtra("format")?.let { settings.recordFormat = it }
                intent.getStringExtra("quality")?.let { settings.recordQuality = it.toInt() }
                intent.getStringExtra("mono")?.let { settings.recordMono = it.toBoolean() }
                val lock = app.shizutalk.security.AppLock.get(context)
                intent.getStringExtra("lock")?.let { lock.setEnabled(it.toBoolean()) }
                intent.getStringExtra("lockAfter")?.let { lock.lockAfterMs = it.toLong() }
                intent.getStringExtra("hideRecents")?.let { lock.hideRecents = it.toBoolean() }
                val rules = app.shizutalk.data.CallRules.get(context)
                intent.getStringExtra("vibrate")?.let { rules.vibrate = it.toBoolean() }
                intent.getStringExtra("floating")?.let { rules.floatingButton = it.toBoolean() }
                intent.getStringExtra("offApps")?.let { v ->
                    rules.offApps.forEach { rules.setApp(app.shizutalk.data.AppKey.parse(it), true) }
                    v.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { rules.setApp(app.shizutalk.data.AppKey.parse(it), false) }
                }
                for (list in app.shizutalk.data.RuleList.entries) {
                    intent.getStringExtra(list.name.lowercase())?.let { v ->
                        rules.entries(list).forEach { rules.remove(list, it.number) }
                        v.split(',').filter { it.isNotBlank() }.forEach { rules.add(list, app.shizutalk.data.RuleEntry(it, null)) }
                    }
                }
                "ok"
            }
            "DECIDE" -> {
                val direction = app.shizutalk.data.Direction.valueOf(intent.getStringExtra("direction") ?: "INCOMING")
                val number = intent.getStringExtra("number")
                val pkg = intent.getStringExtra("app")
                "auto=${settings.autoRecord} mode=${settings.recordMode} direction=$direction number=$number app=$pkg decision=${app.shizutalk.calls.CallDecision.decide(context, direction, number, pkg?.let(app.shizutalk.data.AppKey::parse))}"
            }
            "IMPORT" -> {
                val src = File(context.filesDir, "import/" + intent.getStringExtra("file"))
                require(src.isFile) { "missing $src" }
                val now = System.currentTimeMillis()
                val id = Recorder.newId(now) + "-t"
                val ext = src.extension.ifEmpty { "ogg" }
                val dst = CallStore.newAudioFile(id, ext)
                src.copyTo(dst, overwrite = true)
                val duration = MediaExtractor().run {
                    try {
                        setDataSource(dst.absolutePath)
                        (0 until trackCount).map { getTrackFormat(it) }
                            .firstOrNull { it.containsKey(MediaFormat.KEY_DURATION) }?.getLong(MediaFormat.KEY_DURATION)?.div(1000)
                    } finally {
                        release()
                    }
                } ?: intent.getLongExtra("durationMs", 30_000)
                val split = intent.getBooleanExtra("split", false)
                val fellBack = intent.getLongExtra("fellBack", -1)
                val record = CallRecord(
                    id = id, startedAt = now - duration, endedAt = now,
                    durationMs = duration,
                    number = intent.getStringExtra("number"), name = intent.getStringExtra("name"),
                    direction = if (intent.getStringExtra("direction") == "out") Direction.OUTGOING else Direction.INCOMING,
                    audioFile = dst.name, codec = ext, captureMode = if (split && fellBack < 0) CaptureModes.SPLIT else CaptureModes.MIXED,
                    channels = if (split) 2 else 1, imported = !intent.getBooleanExtra("recorded", false), appPackage = intent.getStringExtra("app"),
                    fellBackAtMs = fellBack, monoSetting = intent.getStringExtra("mono")?.toBoolean(),
                )
                CallStore.save(record)
                id
            }
            "STORAGE" -> {
                val ctx = context.applicationContext
                intent.getStringExtra("since")?.let { settings.storageFolderSince = if (it == "now") System.currentTimeMillis() else it.toLong() }
                intent.getStringExtra("folder")?.let { settings.storageFolder = it.ifEmpty { null } }
                val id = intent.getStringExtra("id") ?: CallStore.calls.value.firstOrNull()?.id
                val call = id?.let { CallStore.get(it) }
                val out = when (intent.getStringExtra("do")) {
                    "settle" -> { app.shizutalk.data.FolderMoves.settle(ctx, id!!); "settle $id" }
                    "sweep" -> { app.shizutalk.data.FolderMoves.sweep(ctx); "sweep" }
                    "all" -> { app.shizutalk.data.FolderMoves.moveAll(ctx, toFolder = true); "moving to folder" }
                    "back" -> { app.shizutalk.data.FolderMoves.moveAll(ctx, toFolder = false); "moving back" }
                    "clip" -> app.shizutalk.calls.CallEdits.clip(ctx, call!!, intent.getLongExtra("start", 0), intent.getLongExtra("end", 5000), intent.getBooleanExtra("m4a", false))?.let { f -> File(ctx.filesDir, "debug/" + f.name).also { f.copyTo(it, true) }.path } ?: "clip failed"
                    "m4a" -> app.shizutalk.calls.CallEdits.m4a(ctx, call!!, mix = true)?.let { f -> File(ctx.filesDir, "debug/" + f.name).also { f.copyTo(it, true) }.path } ?: "m4a failed"
                    "trim" -> app.shizutalk.calls.CallEdits.trim(ctx, id!!, intent.getLongExtra("start", 0), intent.getLongExtra("end", 5000), intent.getBooleanExtra("keep", true)).toString()
                    "share" -> app.shizutalk.calls.CallEdits.forSharing(ctx, call!!, settings.recordQuality)?.let { "${it.path} ${it.length()}" } ?: "share failed"
                    "trash" -> { CallStore.trash(listOf(id!!)); "trashed $id" }
                    "restore" -> { CallStore.restore(listOf(id!!)); "restored $id" }
                    "erase" -> { CallStore.delete(id!!); "erased $id" }
                    "deleteAudio" -> { CallStore.deleteAudio(id!!); "audio deleted $id" }
                    else -> ""
                }
                val p = app.shizutalk.data.FolderMoves.progress.value
                val rows = (CallStore.calls.value + CallStore.bin.value).joinToString("\n") { c ->
                    "${c.id} ${c.title} uri=${c.audioUri?.substringAfterLast("%2F")} copy=${c.copyUri != null} deleted=${c.audioDeleted} missing=${c.audioMissing} bin=${c.deletedAt != null} private=${CallStore.audio(c).isFile} size=${app.shizutalk.data.Recordings.size(ctx, c)} dur=${c.durationMs} t=${c.transcript}"
                }
                "$out\nfolder=${settings.storageFolder?.substringAfterLast("%3A")} since=${settings.storageFolderSince} progress=$p\n$rows"
            }
            "PROCESS" -> {
                val id = intent.getStringExtra("id") ?: CallStore.calls.value.first().id
                CallService.process(context, id, intent.getBooleanExtra("transcribe", true), intent.getBooleanExtra("summarize", false))
                "queued $id"
            }
            "DOWNLOAD_MODEL" -> {
                val model = SummaryModel.byId(intent.getStringExtra("model")) ?: error("unknown model")
                CallService.downloadModel(context, model)
                "queued ${model.id}"
            }
            "DOWNLOAD_PACK" -> {
                val pack = SpeechPack.byId(intent.getStringExtra("pack") ?: "") ?: error("unknown pack")
                CallService.download(context, pack)
                "queued ${pack.id}"
            }
            "DUMP" -> CallStore.calls.value.joinToString("\n\n") { c ->
                val t = CallStore.transcript(c.id)
                "$c\nTRANSCRIPT: " + (t?.segments?.joinToString("\n") { "[${it.startMs}] ${it.speaker}: ${it.text}" } ?: "none")
            }
            "NANO_PRETEND" -> {
                val mode = intent.getStringExtra("mode") ?: "ok"
                Summarizer.standIn = if (mode == "off") null else { tokens ->
                    when {
                        mode == "cancel" -> throw kotlinx.coroutines.CancellationException("pretend")
                        mode == "hang" || mode == "hanghead" && tokens < 100 -> kotlinx.coroutines.awaitCancellation()
                        mode == "nohead" && tokens < 100 -> throw app.shizutalk.summary.NanoLimitException(IllegalStateException("pretend"), 30, null)
                        else -> "Gemini Nano wrote this."
                    }
                }
                "pretending $mode"
            }
            "NANO_STATUS" -> {
                val a = Summarizer.availability()
                "availability=$a model=${Summarizer.modelName()}"
            }
            "NANO_DOWNLOAD" -> {
                Summarizer.ensureModel { d, t -> Log.i(TAG, "nano download $d/$t") }
                "availability=${Summarizer.availability()}"
            }
            "SUMMARIZE_TEXT" -> {
                val file = File(context.filesDir, "import/" + intent.getStringExtra("file"))
                val transcript = TestTranscript.read(file, intent.getStringExtra("language") ?: "he")
                val started = System.currentTimeMillis()
                val result = Summarizer.summarize(transcript, intent.getStringExtra("them") ?: "Caller") { f -> Log.i(TAG, "summarize $f") }
                val took = System.currentTimeMillis() - started
                File(context.filesDir, "debug").apply { mkdirs() }.resolve(file.nameWithoutExtension + ".summary.txt").writeText(result.text)
                "took=${took}ms\nheadline=${result.headline}\n${result.text}"
            }
            "SUMMARIZE_BATCH" -> {
                context.startActivity(
                    Intent(context, BatchActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra("repeat", intent.getIntExtra("repeat", 3))
                        .putExtra("gapms", intent.getIntExtra("gapms", 3000)),
                )
                "started, results in files/debug/batch.txt"
            }
            "LOCAL_TEXT" -> {
                val file = File(context.filesDir, "import/" + intent.getStringExtra("file"))
                val segments = file.readLines().filter { it.isNotBlank() }.mapIndexed { i, line ->
                    val (who, text) = line.split(":", limit = 2).let { if (it.size == 2) it[0].trim() to it[1].trim() else "" to line }
                    Segment(i * 5000L, i * 5000L + 4000, if (who.lowercase() == "me") Speaker.ME else Speaker.THEM, text)
                }
                val transcript = Transcript("test", intent.getStringExtra("language") ?: "en", segments, System.currentTimeMillis())
                intent.getStringExtra("model")?.let { Settings.get(context).summaryModel = SummaryModel.byId(it) }
                intent.getStringExtra("cpu")?.let { app.shizutalk.summary.LocalLlm.cpuOverride = it }
                val started = System.currentTimeMillis()
                val result = Summarizer.summarizeLocally(context, transcript, intent.getStringExtra("them") ?: "Caller")
                "took=${System.currentTimeMillis() - started}ms model=${LocalModel.inUse(context)?.id} cpu=${app.shizutalk.summary.LocalLlm.cpu}\nheadline=${result.headline}\n${result.text}"
            }
            "RAW" -> {
                val system = File(context.filesDir, "import/" + intent.getStringExtra("system")).readText()
                val text = File(context.filesDir, "import/" + intent.getStringExtra("file")).readText()
                val started = System.currentTimeMillis()
                val out = Summarizer.raw(system, text)
                "took=${System.currentTimeMillis() - started}ms\n$out"
            }
            "HEADLINE" -> {
                val id = intent.getStringExtra("id") ?: error("missing id")
                val summary = CallStore.get(id)?.summary ?: error("no summary")
                val language = CallStore.transcript(id)?.language?.let(app.shizutalk.summary.SummaryPrompt::languageName)
                val started = System.currentTimeMillis()
                var out: String? = null
                Summarizer.headlinesLocally(context, listOf(summary to language)) { _, h -> out = h }
                "took=${System.currentTimeMillis() - started}ms\nheadline=$out"
            }
            "TRIM" -> {
                val id = intent.getStringExtra("id") ?: error("missing id")
                val ms = intent.getLongExtra("ms", 0)
                val record = CallStore.get(id) ?: error("no call $id")
                val ok = app.shizutalk.calls.AudioTrim.dropStart(CallStore.audio(record), ms)
                if (ok) CallStore.update(id) { it.copy(durationMs = it.durationMs - ms) }
                "trimmed=$ok"
            }
            "PROBE" -> {
                val b = Access.capture(context).probe()
                b.keySet().joinToString(" ") { "$it=${b.get(it)}" }
            }
            "SHIZUKU" -> "way=${Access.way(context)} status=${Access.status(context)} as=${Access.runningAs(context)}"
            "CALL_APP" -> {
                val uid = intent.getIntExtra("uid", -1)
                val pkg = intent.getStringExtra("pkg")
                val packages = if (uid >= 0) app.shizutalk.calls.CallApps.packagesFor(context, uid) else null
                "uid=$uid packages=$packages name=${pkg?.let { app.shizutalk.calls.CallApps.name(context, it) }}"
            }
            "REC_START" -> Recorder.start(context, Direction.OUTGOING, intent.getStringExtra("number"), intent.getBooleanExtra("discardable", false)) ?: "started ${settings.activeCallId}"
            "CALL_APPS" -> {
                val rules = app.shizutalk.data.CallRules.get(context)
                app.shizutalk.calls.CallApps.choices(context).all.joinToString(" ") { "$it=${app.shizutalk.calls.CallApps.name(context, it.packageName)}" } + " off=${rules.offApps} anyOff=${app.shizutalk.calls.CallApps.anyOff(context)}"
            }
            "WIFI_TONE" -> if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) "no microphone permission" else {
                val am = context.getSystemService(android.media.AudioManager::class.java)
                val seconds = intent.getIntExtra("seconds", 10)
                val rate = 48_000
                val pcm = ShortArray(rate) { (12_000 * kotlin.math.sin(2 * Math.PI * 440 * it / rate)).toInt().toShort() }
                val track = android.media.AudioTrack.Builder()
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                    )
                    .setAudioFormat(
                        android.media.AudioFormat.Builder().setSampleRate(rate).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build(),
                    )
                    .setBufferSizeInBytes(rate).build()
                kotlin.concurrent.thread {
                    if (intent.getBooleanExtra("mode", true)) am.mode = android.media.AudioManager.MODE_IN_COMMUNICATION
                    val mic = android.media.AudioRecord(
                        android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, android.media.AudioFormat.CHANNEL_IN_MONO,
                        android.media.AudioFormat.ENCODING_PCM_16BIT, rate,
                    )
                    mic.startRecording()
                    track.play()
                    val heard = StringBuilder()
                    val own = ShortArray(rate)
                    repeat(seconds) {
                        track.write(pcm, 0, pcm.size)
                        val n = mic.read(own, 0, own.size, android.media.AudioRecord.READ_NON_BLOCKING)
                        heard.append(" ${(0 until n).maxOfOrNull { i -> kotlin.math.abs(own[i].toInt()) }}/${mic.activeRecordingConfiguration?.isClientSilenced}")
                    }
                    Log.i("ShizuTalkDebug", "caller microphone per second:$heard")
                    mic.release()
                    track.stop()
                    track.release()
                    am.mode = android.media.AudioManager.MODE_NORMAL
                }
                "playing $seconds s"
            }
            "IDENTIFY" -> "app=${app.shizutalk.calls.CallApps.identify(context)}"
            "DISCARD" -> {
                val id = settings.activeCallId
                if (id == null) "nothing was recording" else {
                    app.shizutalk.calls.CallApps.discard(context, id, intent.getStringExtra("app") ?: "debug")
                    "discarding $id"
                }
            }
            "REC_STOP" -> Recorder.stop(context)?.toString() ?: "nothing was recording"
            "NOTIFY_RESULT" -> {
                val call = intent.getStringExtra("id")?.let { CallStore.get(it) } ?: CallStore.calls.value.first()
                Notifications.result(context, call.id, call.title, context.getString(app.shizutalk.R.string.result_saved), Notifications.Result.SAVED)
                "notified ${call.id}"
            }
            "CONVERT" -> {
                val id = intent.getStringExtra("id") ?: CallStore.calls.value.first().id
                val start = System.currentTimeMillis()
                val ok = app.shizutalk.calls.Formats.convert(context, id, intent.getStringExtra("format") ?: "mp3", settings.recordQuality)
                "ok=$ok took=${System.currentTimeMillis() - start}ms ${CallStore.get(id)}"
            }
            "SHARE_MIX" -> {
                val id = intent.getStringExtra("id") ?: CallStore.calls.value.first().id
                val call = CallStore.get(id)!!
                val started = System.nanoTime()
                val file = when (intent.getStringExtra("kind")) {
                    "m4a" -> app.shizutalk.calls.CallEdits.m4a(context, call, mix = intent.getBooleanExtra("mix", true))
                    "clip" -> app.shizutalk.calls.CallEdits.clip(context, call, intent.getLongExtra("start", 0), intent.getLongExtra("end", 5000), intent.getBooleanExtra("m4a", false))
                    else -> app.shizutalk.calls.CallEdits.forSharing(context, call, settings.recordQuality)
                }
                val took = (System.nanoTime() - started) / 1_000_000
                if (file == null) "failed took=${took}ms" else {
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                    val columns = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        if (c.moveToFirst()) (0 until c.columnCount).joinToString(" ") { "${c.getColumnName(it)}=${c.getString(it)}" } else ""
                    }
                    val copy = File(context.filesDir, "debug/share.${file.extension}").also { file.copyTo(it, true) }
                    "took=${took}ms file=${file.absolutePath} bytes=${file.length()}\nuri=$uri\ntype=${context.contentResolver.getType(uri)}\n$columns\ncopy=${copy.path}"
                }
            }
            "SHARE_OLD" -> {
                val id = intent.getStringExtra("id") ?: CallStore.calls.value.first().id
                val call = CallStore.get(id)!!
                val started = System.nanoTime()
                val local = app.shizutalk.data.Recordings.local(context, call) ?: error("unreadable")
                val out = File(context.cacheDir, "clips/old-mix.${local.file.extension}").apply { parentFile?.mkdirs(); delete() }
                val ok = try {
                    app.shizutalk.calls.Encode.file(local.file, out, app.shizutalk.calls.Formats.of(call), settings.recordQuality, mix = true)
                } finally {
                    local.release()
                }
                "ok=$ok took=${(System.nanoTime() - started) / 1_000_000}ms bytes=${out.length()}"
            }
            "DECODE" -> {
                val file = File(context.filesDir, intent.getStringExtra("file") ?: "debug/share.ogg")
                var rate = 0
                var channels = 0
                var frames = 0L
                val sums = DoubleArray(2)
                val started = System.nanoTime()
                val ok = app.shizutalk.calls.Pcm.decode(file, onFormat = { r, c -> rate = r; channels = c }) { pcm, n ->
                    for (i in 0 until n * channels) sums[(i % channels).coerceAtMost(1)] += pcm[i].toDouble() * pcm[i]
                    frames += n
                    true
                }
                val rms = sums.take(channels.coerceIn(1, 2)).map { Math.round(Math.sqrt(it / frames.coerceAtLeast(1))) }
                "ok=$ok took=${(System.nanoTime() - started) / 1_000_000}ms rate=$rate channels=$channels ms=${if (rate > 0) frames * 1000 / rate else 0} rms=$rms"
            }
            "PLAYHEAD" -> kotlinx.coroutines.withContext(Dispatchers.Main) {
                val until = System.currentTimeMillis() + intent.getIntExtra("ms", 5_000)
                val out = StringBuilder()
                while (System.currentTimeMillis() < until) {
                    val p = app.shizutalk.player.Playback.current
                    out.append("${System.currentTimeMillis()} ${p?.currentPosition} ${p?.isPlaying} ${p?.playbackParameters?.speed}\n")
                    kotlinx.coroutines.delay(intent.getIntExtra("every", 50).toLong())
                }
                out.toString()
            }
            "SHARE_NAME" -> {
                val title = intent.getStringExtra("title")
                val number = intent.getStringExtra("number")
                app.shizutalk.data.ShareNames.base(CallRecord(id = "x", startedAt = System.currentTimeMillis(), name = title, number = number, audioFile = "x.ogg"))
            }
            "IMPORT_FILES" -> {
                val names = (intent.getStringExtra("files") ?: "").split('|').filter { it.isNotBlank() }
                val uris = names.map { android.net.Uri.fromFile(File(context.filesDir, "import/$it")) }
                app.shizutalk.calls.Imports.dismiss()
                app.shizutalk.calls.Imports.start(context, uris)
                while (app.shizutalk.calls.Imports.running) kotlinx.coroutines.delay(200)
                "${app.shizutalk.calls.Imports.progress.value}"
            }
            "AI_SEARCH" -> DebugAiSearch.handle(context, intent)
            "CONTACT" -> DebugContacts.handle(context, intent)
            "DRIVE" -> DebugDrive.handle(context, intent)
            "SPEECH_DECODE" -> app.shizutalk.transcription.DebugDecode.handle(context, intent)
            "SEARCH" -> {
                val q = intent.getStringExtra("q") ?: ""
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    app.shizutalk.ui.SearchSession.asked.value = false
                    app.shizutalk.ui.SearchSession.ignored.value = emptySet()
                    app.shizutalk.ui.SearchSession.query.value = q
                }
                "query=$q terms=${app.shizutalk.search.TextNorm.terms(q)}"
            }
            "CHOSEN_FORMAT" -> {
                val id = intent.getStringExtra("id") ?: CallStore.calls.value.first().id
                Recorder.toChosenFormat(context, CallStore.get(id)!!).toString()
            }
            else -> "unknown action"
        }
    }

    companion object {
        const val TAG = "ShizuTalkDebug"
    }
}
