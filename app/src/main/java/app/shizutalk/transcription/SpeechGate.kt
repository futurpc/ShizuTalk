package app.shizutalk.transcription

import app.shizutalk.data.Segment
import app.shizutalk.data.Transcript
import kotlin.math.log10

object SpeechGate {
    const val MIN_LINE_SNR_DB = 8f
    const val MIN_WORDS = 3
    const val MIN_WORDS_SHORT_CALL = 2
    const val SHORT_CALL_MS = 10_000L
    const val MIN_SUMMARY_WORDS = 10
    const val NEARBY_MS = 3_000L
    private const val FRAME_MS = 10L
    private const val ZERO = 1e-12f

    private val wordRe = Regex("[\\p{L}\\p{N}]+(?:['\u2019\u05F3][\\p{L}\\p{N}]+)*")
    private val fillers = setOf(
        "to", "the", "a", "uh", "um", "hmm", "mm", "mhm", "huh", "uh huh", "oh", "ah", "eh",
        "אה", "אהה", "אמ", "אמם", "הממ", "ממ", "מממ",
    )

    private val unspaced = setOf(
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR,
    )

    fun words(text: String): Int {
        val letters = text.codePoints().filter { Character.isLetter(it) && Character.UnicodeScript.of(it) in unspaced }.count().toInt()
        val spaced = wordRe.findAll(text).count { m -> m.value.codePoints().noneMatch { Character.UnicodeScript.of(it) in unspaced } }
        return spaced + (letters + 1) / 2
    }

    fun words(t: Transcript): Int = t.segments.sumOf { words(it.text) }

    fun summarizable(t: Transcript): Boolean = words(t) >= MIN_SUMMARY_WORDS

    fun isFiller(text: String): Boolean =
        wordRe.findAll(text.lowercase()).joinToString(" ") { it.value } in fillers

    class Level(private val energy: FloatArray, private val frames: Int) {
        private val db = FloatArray(frames) { toDb(energy[it]) }
        val floorDb: Float? = run {
            val voiced = (0 until frames).filter { energy[it] > ZERO }.map { db[it] }
            if (voiced.isEmpty()) null else percentile(voiced.sorted(), 0.10f)
        }

        fun snrDb(fromMs: Long, toMs: Long): Float? {
            val floor = floorDb ?: return null
            val from = (fromMs / FRAME_MS).toInt().coerceIn(0, frames)
            val to = maxOf(from + 1, (toMs / FRAME_MS).toInt()).coerceAtMost(frames)
            if (to <= from) return null
            val peak = percentile((from until to).map { db[it] }.sorted(), 0.95f)
            return peak - floor
        }
    }

    fun minWords(durationMs: Long?): Int =
        if (durationMs != null && durationMs in 1 until SHORT_CALL_MS) MIN_WORDS_SHORT_CALL else MIN_WORDS

    fun clean(segments: List<Segment>, durationMs: Long? = null, snr: (Segment) -> Float?): List<Segment> {
        val loud = segments.filter { s -> snr(s)?.let { it >= MIN_LINE_SNR_DB } ?: true }
        val kept = loud.filterIndexed { i, s ->
            !isFiller(s.text) || loud.withIndex().any { (j, o) ->
                j != i && o.startMs < s.endMs + NEARBY_MS && o.endMs > s.startMs - NEARBY_MS
            }
        }
        return if (kept.sumOf { words(it.text) } < minWords(durationMs)) emptyList() else kept
    }

    private fun toDb(e: Float): Float = 10f * log10(maxOf(e, ZERO))

    private fun percentile(sorted: List<Float>, q: Float): Float =
        sorted[((sorted.size - 1) * q).toInt().coerceIn(0, sorted.size - 1)]
}
