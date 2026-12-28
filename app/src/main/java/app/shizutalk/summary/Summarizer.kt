package app.shizutalk.summary

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.ModelReleaseStage
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generationConfig
import com.google.mlkit.genai.prompt.modelConfig
import android.util.Log
import android.content.Context
import app.shizutalk.data.Transcript
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.timeout
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds

object Summarizer {
    private const val TAG = "ShizuTalkSummary"
    enum class Availability { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

    private const val OUTPUT_TOKENS = 512
    private const val HEADLINE_TOKENS = 40
    const val TEMPERATURE = 0.1f
    const val TOP_K = 1
    const val SEED = 1
    const val SETTINGS = "temperature=$TEMPERATURE topK=$TOP_K seed=$SEED"

    class Summary(val text: String, val headline: String?, val limit: NanoLimitException? = null) {
        val headlinePending: Boolean get() = limit != null
    }
    private const val MARGIN_TOKENS = 200
    private const val CHECK_MS = 30_000L
    private const val STALL_MS = 60_000L
    private const val ANSWER_MS = 180_000L

    private val model: GenerativeModel by lazy {
        Generation.getClient(generationConfig {
            modelConfig = modelConfig {
                releaseStage = ModelReleaseStage.STABLE
                preference = ModelPreference.FULL
            }
        })
    }

    @Volatile internal var standIn: (suspend (Int) -> String)? = null

    @Volatile var known: Availability? = null
        private set

    suspend fun availability(): Availability = (if (standIn != null) Availability.AVAILABLE else check()).also { known = it }

    private suspend fun check(): Availability = try {
        val status = withTimeout(CHECK_MS) { model.checkStatus() }
        Log.i(TAG, "Gemini Nano status $status")
        when (status) {
            FeatureStatus.AVAILABLE -> Availability.AVAILABLE
            FeatureStatus.DOWNLOADABLE -> Availability.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> Availability.DOWNLOADING
            else -> Availability.UNAVAILABLE
        }
    } catch (t: Throwable) {
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Gemini Nano status check failed", t)
        known ?: Availability.UNAVAILABLE
    }

    suspend fun ensureModel(onProgress: (Long, Long) -> Unit = { _, _ -> }) = nanoCall { fetchModel(onProgress) }

    @OptIn(FlowPreview::class)
    private suspend fun fetchModel(onProgress: (Long, Long) -> Unit) {
        if (availability() == Availability.AVAILABLE) return
        var total = 0L
        var failure: Throwable? = null
        model.download().timeout(STALL_MS.milliseconds).collect { status ->
            when (status) {
                is DownloadStatus.DownloadStarted -> total = status.bytesToDownload
                is DownloadStatus.DownloadProgress -> onProgress(status.totalBytesDownloaded, total)
                is DownloadStatus.DownloadFailed -> failure = status.e
                DownloadStatus.DownloadCompleted -> Unit
                else -> Unit
            }
        }
        failure?.let { throw it }
    }

    suspend fun modelName(): String? = runCatching { model.getBaseModelName() }.getOrNull()

    private interface Engine {
        val local: Boolean get() = false
        suspend fun limit(): Int
        suspend fun tokens(system: String, text: String): Int
        suspend fun generate(system: String, text: String, maxTokens: Int = OUTPUT_TOKENS): String
    }

    private val nano = object : Engine {
        override suspend fun limit() = runCatching { model.getTokenLimit() }.getOrDefault(4000)
        override suspend fun tokens(system: String, text: String) = this@Summarizer.tokens(system, text)
        override suspend fun generate(system: String, text: String, maxTokens: Int) = this@Summarizer.generate(system, text, maxTokens)
    }

    private class Local(private val session: LocalLlm.Session) : Engine {
        override val local = true
        override suspend fun limit() = LocalLlm.CONTEXT
        override suspend fun tokens(system: String, text: String) = session.tokens(system, text)
        override suspend fun generate(system: String, text: String, maxTokens: Int) = session.generate(system, text, maxTokens)
    }

    suspend fun summarize(transcript: Transcript, them: String, withHeadline: Boolean = true, onProgress: (Float) -> Unit = {}): Summary =
        nanoCall { summarize(nano, transcript, them, withHeadline, onProgress) }

    private suspend fun <T> localSession(context: Context, block: suspend LocalLlm.Session.() -> T): T {
        val model = LocalModel.required(context)
        return LocalLlm.session(LocalModel.file(context, model), model.chat, block)
    }

    suspend fun summarizeLocally(context: Context, transcript: Transcript, them: String, withHeadline: Boolean = true, onProgress: (Float) -> Unit = {}): Summary =
        localSession(context) { summarize(Local(this), transcript, them, withHeadline, onProgress) }

    suspend fun headline(summary: String, language: String?): String? = nanoCall { headline(nano, summary, language) }

    private suspend fun <T> nanoCall(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Gemini Nano gave up", e)
        throw NanoLimitException(e, NanoLimits.BUSY, null)
    } catch (t: Throwable) {
        throw NanoLimits.limitOf(t) ?: t
    }

    suspend fun headlinesLocally(context: Context, items: List<Pair<String, String?>>, each: (Int, String?) -> Unit) =
        localSession(context) {
            val engine = Local(this)
            items.forEachIndexed { i, (summary, language) -> each(i, headline(engine, summary, language)) }
        }

    private suspend fun headline(engine: Engine, summary: String, language: String?): String? {
        val body = SummaryPrompt.summaryBody(summary)
        if (body.isBlank()) return null
        return try {
            SummaryPrompt.headline(engine.generate(SummaryPrompt.headlineSystem(language), body, HEADLINE_TOKENS))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (!engine.local) NanoLimits.limitOf(t)?.let { throw it }
            Log.w(TAG, "Headline failed", t)
            null
        }
    }

    private suspend fun summarize(engine: Engine, transcript: Transcript, them: String, withHeadline: Boolean, onProgress: (Float) -> Unit): Summary {
        val language = SummaryPrompt.languageName(transcript.language)
        val text = summaryText(engine, transcript, them, onProgress)
        if (!withHeadline) return Summary(text, null)
        return try {
            Summary(text, headline(engine, text, language) ?: SummaryPrompt.fallbackHeadline(text))
        } catch (e: NanoLimitException) {
            Summary(text, null, e)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (engine.local) throw e
            Summary(text, null, NanoLimitException(e, NanoLimits.BUSY, null))
        }
    }

    private suspend fun summaryText(engine: Engine, transcript: Transcript, them: String, onProgress: (Float) -> Unit): String {
        val language = SummaryPrompt.languageName(transcript.language)
        val limit = engine.limit()
        val system = if (engine.local) SummaryPrompt.localSystem(language) else SummaryPrompt.system(language)
        val whole = SummaryPrompt.transcriptText(transcript.segments, them)
        val budget = limit - OUTPUT_TOKENS - MARGIN_TOKENS
        if (engine.tokens(system, whole) <= budget) {
            onProgress(0.4f)
            val summary = SummaryPrompt.concise(SummaryPrompt.clean(engine.generate(system, whole)), SummaryPrompt.maxFacts(engine.local), transcript.language)
            onProgress(0.8f)
            return summary
        }

        val charsPerToken = whole.length.toFloat() / engine.tokens("", whole).coerceAtLeast(1)
        var maxChars = ((budget - engine.tokens(SummaryPrompt.partSystem(language), "")) * charsPerToken * 0.9f).toInt()
        var parts = SummaryPrompt.chunk(transcript.segments, maxChars, them)
        while (parts.any { engine.tokens(SummaryPrompt.partSystem(language), SummaryPrompt.transcriptText(it, them)) > budget }) {
            maxChars = (maxChars * 0.8f).toInt()
            parts = SummaryPrompt.chunk(transcript.segments, maxChars, them)
        }
        val notes = parts.mapIndexed { i, part ->
            onProgress(i.toFloat() / (parts.size + 1))
            val text = "Part ${i + 1} of ${parts.size}:\n" + SummaryPrompt.transcriptText(part, them)
            SummaryPrompt.clean(engine.generate(SummaryPrompt.partSystem(language), text))
        }
        onProgress(parts.size.toFloat() / (parts.size + 1))
        val combined = notes.mapIndexed { i, n -> "Notes on part ${i + 1}:\n$n" }.joinToString("\n\n")
        return SummaryPrompt.concise(SummaryPrompt.clean(engine.generate(SummaryPrompt.combineSystem(language, engine.local), combined)), SummaryPrompt.maxFacts(engine.local), transcript.language)
    }

    suspend fun raw(system: String, text: String): String = generate(system, text)

    private suspend fun tokens(system: String, text: String): Int {
        val request = if (system.isEmpty()) generateContentRequest(TextPart(text)) {}
        else generateContentRequest(SystemInstruction(system), TextPart(text)) {}
        return runCatching { model.countTokens(request).totalTokens }.getOrElse { (system.length + text.length) / 2 }
    }

    private suspend fun generate(system: String, text: String, maxTokens: Int = OUTPUT_TOKENS): String {
        standIn?.let { return withTimeout(ANSWER_MS) { it(maxTokens) } }
        val request = generateContentRequest(SystemInstruction(system), TextPart(text)) {
            temperature = TEMPERATURE
            topK = TOP_K
            seed = SEED
            maxOutputTokens = maxTokens
        }
        val response = withTimeout(ANSWER_MS) { model.generateContent(request) }
        return response.candidates.firstOrNull()?.text.orEmpty()
    }
}
