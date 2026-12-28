package app.shizutalk.transcription

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallSides
import app.shizutalk.data.Segment
import app.shizutalk.data.Settings
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import java.io.File
import java.util.Locale

object Speech {
    private const val TAG = "ShizuTalkSpeech"
    private var root: File? = null
    private var engine: SpeechEngine? = null

    fun modelsRoot(context: Context): File =
        root ?: File(context.filesDir, "speech").also { it.mkdirs(); root = it }

    fun pack(context: Context): SpeechPack {
        val fallback = SpeechPack.forLocale(Locale.getDefault())
        return Settings.get(context).packId?.let { SpeechPack.byId(it, fallback) } ?: fallback
    }

    fun isInstalled(context: Context, pack: SpeechPack): Boolean = pack.isInstalled(modelsRoot(context))

    fun hasUpdate(context: Context, pack: SpeechPack): Boolean = pack.hasUpdate(modelsRoot(context))

    fun fits(context: Context, pack: SpeechPack): Boolean {
        val mi = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        return mi.totalMem / (1024 * 1024) >= pack.minDeviceRamMb
    }

    fun download(context: Context, pack: SpeechPack, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        PackDownloader.download(pack.model, modelsRoot(context), object : PackDownloader.Progress {
            override fun onProgress(done: Long, total: Long) = onProgress(done, total)
            override fun isCancelled(): Boolean = cancelled()
        }, this)
        dropReplaced(context, pack)
    }

    @Synchronized
    fun delete(context: Context, pack: SpeechPack) {
        engine?.release()
        val root = modelsRoot(context)
        val active = pack.active(root)
        PackDownloader.delete(active, root)
        if (active != pack.model) PackDownloader.delete(pack.model, root)
    }

    fun sharing(context: Context, pack: SpeechPack): List<SpeechPack> = pack.sharing(modelsRoot(context))

    @Synchronized
    private fun dropReplaced(context: Context, pack: SpeechPack) {
        val root = modelsRoot(context)
        val replaced = pack.replacedModels(root, pack(context))
        if (replaced.isEmpty()) return
        engine?.release()
        replaced.forEach { PackDownloader.delete(it, root) }
    }

    @Synchronized
    fun transcribe(
        context: Context,
        record: CallRecord,
        audio: File,
        pack: SpeechPack,
        onProgress: (Float) -> Unit,
        cancelled: () -> Boolean,
    ): Transcript {
        val e = engine ?: SpeechEngine(modelsRoot(context)).also { engine = it }
        fun job(from: Float, span: Float) = object : SpeechEngine.Job {
            override fun onProgress(fraction: Float) = onProgress(from + span * fraction)
            override fun isCancelled(): Boolean = cancelled()
        }
        val hotwords = Hotwords.forCall(context, modelsRoot(context), pack, record.name)
        val started = System.nanoTime()
        val segments: List<Segment>
        val raw: List<Segment>
        val silent: Boolean
        val analysis: SpeechEngine.Analysis
        if (record.sidesSeparated) {
            val mine = SpeechEngine.analyse(audio, 0, job(0f, 0f))
            val theirs = SpeechEngine.analyse(audio, 1, job(0f, 0f))
            onProgress(0.1f)
            val (mineLeaked, theirsLeaked) = Crosstalk.split(mine.energy, mine.frames, theirs.energy, theirs.frames)
            val me = e.transcribe(audio, 0, pack, hotwords, job(0.1f, 0.45f), mine, mineLeaked).map { it.toSegment(Speaker.ME) }
            val them = e.transcribe(audio, 1, pack, hotwords, job(0.55f, 0.45f), theirs, theirsLeaked).map { it.toSegment(Speaker.THEM) }
            val levels = mapOf(Speaker.ME to level(mine), Speaker.THEM to level(theirs))
            raw = TranscriptMerge.merge(me, them)
            segments = SpeechGate.clean(raw, record.durationMs) { levels[it.speaker]?.snrDb(it.startMs, it.endMs) }
            silent = SpeechEngine.isSilent(mine) && SpeechEngine.isSilent(theirs)
            analysis = mine
        } else if (CallSides.splitUntilMs(record) > 0) {
            val mine = SpeechEngine.analyse(audio, 0, job(0f, 0f))
            val theirs = SpeechEngine.analyse(audio, 1, job(0f, 0f))
            val all = SpeechEngine.analyse(audio, -1, job(0f, 0f))
            onProgress(0.1f)
            val cut = SideCut.frames(CallSides.splitUntilMs(record))
            val (mineLeaked, theirsLeaked) = Crosstalk.split(mine.energy, minOf(cut, mine.frames), theirs.energy, minOf(cut, theirs.frames))
            val me = e.transcribe(audio, 0, pack, hotwords, job(0.1f, 0.3f), mine, SideCut.mutedFrom(mineLeaked, cut, mine.frames))
                .map { it.toSegment(Speaker.ME) }
            val them = e.transcribe(audio, 1, pack, hotwords, job(0.4f, 0.3f), theirs, SideCut.mutedFrom(theirsLeaked, cut, theirs.frames))
                .map { it.toSegment(Speaker.THEM) }
            val rest = e.transcribe(audio, -1, pack, hotwords, job(0.7f, 0.3f), all, SideCut.mutedBefore(cut, all.frames))
                .map { it.toSegment(Speaker.UNKNOWN) }
            val levels = mapOf(Speaker.ME to level(mine), Speaker.THEM to level(theirs), Speaker.UNKNOWN to level(all))
            raw = TranscriptMerge.merge(me, them, rest)
            segments = SpeechGate.clean(raw, record.durationMs) { levels[it.speaker]?.snrDb(it.startMs, it.endMs) }
            silent = SpeechEngine.isSilent(all)
            analysis = all
        } else {
            val all = SpeechEngine.analyse(audio, -1, job(0f, 0f))
            val pieces = e.transcribe(audio, -1, pack, hotwords, job(0f, 1f), all, null).map { it.toSegment(Speaker.UNKNOWN) }
            val level = level(all)
            raw = TranscriptMerge.merge(pieces)
            segments = SpeechGate.clean(raw, record.durationMs) { level.snrDb(it.startMs, it.endMs) }
            silent = SpeechEngine.isSilent(all)
            analysis = all
        }
        onProgress(1f)
        val tookMs = (System.nanoTime() - started) / 1_000_000
        val audioMs = analysis.samples * 1000 / SpeechEngine.RATE
        Log.i(
            TAG,
            "pack=${pack.id} in=${analysis.inputRate}Hz/${analysis.inputChannels}ch out=${SpeechEngine.RATE}Hz " +
                "above4500Hz=${"%.0f".format(Locale.ROOT, analysis.band.db())}dB audio=${audioMs}ms took=${tookMs}ms " +
                "rtf=${"%.3f".format(Locale.ROOT, tookMs.toFloat() / audioMs.coerceAtLeast(1))} " +
                "beam=${hotwords.isNotEmpty()} hotwords=${hotwords.count { it == '/' } + if (hotwords.isEmpty()) 0 else 1}",
        )
        val kept = segments.toSet()
        val language = pack.languageOf(segments.joinToString(" ") { it.text })
        return Transcript(
            pack.id, language, segments, System.currentTimeMillis(),
            silent = silent && segments.isEmpty(),
            dropped = raw.filter { it !in kept },
        )
    }

    @Synchronized
    fun release() {
        engine?.release()
        engine = null
    }

    private fun level(a: SpeechEngine.Analysis) = SpeechGate.Level(a.energy, a.frames)

    private fun SpeechEngine.Piece.toSegment(speaker: Speaker) =
        Segment(from * 1000 / SpeechEngine.RATE, to * 1000 / SpeechEngine.RATE, speaker, text)
}
