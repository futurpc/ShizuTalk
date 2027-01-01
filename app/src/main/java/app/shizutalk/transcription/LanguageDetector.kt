package app.shizutalk.transcription

import android.content.Context
import android.util.Log
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.math.abs

object LanguageDetector {
    private const val TAG = "ShizuTalkSpeech"
    private const val ASSET = "tinylid.bin"
    private const val SKIP_MS = 8_000L
    private const val LISTEN_MS = 45_000L
    private const val SHORT_MS = 30_000L
    private const val MOST = 4
    private const val SURE = 0.5f
    private const val AGREED = 0.6f

    data class Vote(val pack: SpeechPack, val sure: Float)

    data class Span(val fromMs: Long, val toMs: Long)

    private class Enough : RuntimeException() {
        override fun fillInStackTrace(): Throwable = this
    }

    internal fun spans(durationMs: Long): List<Span> {
        if (durationMs <= 0) return listOf(Span(0, LISTEN_MS))
        val start = if (durationMs > SHORT_MS) SKIP_MS else 0L
        val rest = durationMs - start
        val count = (rest / LISTEN_MS).coerceIn(1, MOST.toLong())
        val step = rest / count
        return (0 until count).map { Span(start + it * step, start + it * step + minOf(LISTEN_MS, step)) }
    }

    internal fun winner(votes: List<Vote>): Vote? {
        val sums = votes.groupBy { it.pack }.mapValues { (_, v) -> v.sumOf { it.sure.toDouble() }.toFloat() }
        val best = sums.maxByOrNull { it.value } ?: return null
        val strongest = votes.filter { it.pack == best.key }.maxOf { it.sure }
        if (strongest < SURE || best.value < AGREED * sums.values.sum()) return null
        return Vote(best.key, best.value / votes.size)
    }

    fun detect(context: Context, audio: File, durationMs: Long, candidates: List<SpeechPack>): Vote? {
        if (candidates.size < 2) return null
        val started = System.nanoTime()
        val codes = candidates.joinToString(",") { it.code }
        var lid = 0L
        return try {
            val model = context.assets.open(ASSET).use { GZIPInputStream(it).readBytes() }
            val big = TinyAsr.pin()
            lid = TinyAsr.lidNew(model, candidates.first().model.path(Speech.modelsRoot(context), 1), big.coerceAtLeast(1))
            val votes = listen(audio, spans(durationMs)).mapNotNull { clip ->
                val sure = FloatArray(1)
                val code = TinyAsr.lidDetect(lid, clip, clip.size, codes, sure)
                candidates.firstOrNull { it.code == code }?.let { Vote(it, sure[0]) }
            }
            val found = winner(votes)
            Log.i(TAG, "language: $votes -> $found in ${(System.nanoTime() - started) / 1_000_000} ms")
            found
        } catch (e: Exception) {
            Log.w(TAG, "could not detect the language", e)
            null
        } finally {
            if (lid != 0L) TinyAsr.lidFree(lid)
            TinyAsr.unpin()
        }
    }

    private fun listen(audio: File, spans: List<Span>): List<FloatArray> {
        val rate = AudioStream.RATE
        val from = spans.map { it.fromMs * rate / 1000 }
        val clips = spans.map { FloatArray(((it.toMs - it.fromMs) * rate / 1000).toInt()) }
        val filled = IntArray(spans.size)
        var pos = 0L
        try {
            AudioStream.decode(audio, -1) { y, n ->
                clips.forEachIndexed { k, clip ->
                    val start = maxOf(from[k], pos)
                    val end = minOf(from[k] + clip.size, pos + n)
                    if (start < end) {
                        y.copyInto(clip, (start - from[k]).toInt(), (start - pos).toInt(), (end - pos).toInt())
                        filled[k] = (end - from[k]).toInt()
                    }
                }
                pos += n
                if (pos >= from.last() + clips.last().size) throw Enough()
            }
        } catch (_: Enough) {
        }
        return clips.mapIndexed { k, clip -> clip.copyOf(filled[k]) }.filter { it.size >= rate }.onEach(::level)
    }

    private fun level(clip: FloatArray) {
        val peak = clip.maxOf { abs(it) }
        if (peak <= 0.001f || peak >= 0.5f) return
        val gain = 0.89f / peak
        for (i in clip.indices) clip[i] *= gain
    }
}
