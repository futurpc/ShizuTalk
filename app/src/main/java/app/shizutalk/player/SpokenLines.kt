package app.shizutalk.player

import app.shizutalk.data.Segment
import app.shizutalk.data.WordTime
import app.shizutalk.data.WordTimes

data class Spoken(val line: Int, val startMs: Long, val word: WordTime?)

class SpokenLines(segments: List<Segment>) {
    private class Line(val index: Int, val words: List<WordTime>, val startMs: Long, val endMs: Long)

    private val lines = segments.mapIndexed { i, s ->
        val words = WordTimes.of(s)
        Line(i, words, words.firstOrNull()?.startMs ?: s.startMs, words.maxOfOrNull { it.endMs } ?: minOf(s.endMs, s.startMs + LINE_MS + s.text.length * LETTER_MS))
    }
    private val ordered = lines.sortedBy { it.startMs }
    private val turns = segments.map { it.startMs }.sorted().toLongArray()
    private val reach = LongArray(ordered.size).also { reach ->
        var last = Long.MIN_VALUE
        ordered.forEachIndexed { i, l ->
            last = maxOf(last, l.endMs + HOLD_MS)
            reach[i] = last
        }
    }

    fun at(ms: Long): List<Spoken> {
        val said = ArrayList<Spoken>(2)
        var resting: Spoken? = null
        var whole: Spoken? = null
        var i = lastStarted(ordered.size, ms) { ordered[it].startMs }
        while (i >= 0 && reach[i] > ms) {
            val line = ordered[i--]
            if (line.words.isEmpty()) {
                if (whole == null && ms < line.endMs) whole = Spoken(line.index, line.startMs, null)
                continue
            }
            val at = lastStarted(line.words.size, ms) { line.words[it].startMs }
            val word = line.words[at]
            val next = line.words.getOrNull(at + 1)
            val spoken = Spoken(line.index, word.startMs, word)
            when {
                ms < word.endMs || next != null && next.startMs - word.endMs <= HOLD_MS -> said += spoken
                ms < word.endMs + HOLD_MS && (resting == null || resting.startMs < word.startMs) -> resting = spoken
            }
        }
        whole?.let { said += it }
        return if (said.isEmpty()) listOfNotNull(resting?.takeIf { !turnedAfter(it, ms) }) else said
    }

    private fun turnedAfter(rested: Spoken, ms: Long): Boolean {
        val turn = lastStarted(turns.size, ms) { turns[it] }
        return turn >= 0 && turns[turn] >= (rested.word?.endMs ?: return false)
    }

    fun startAt(line: Int, offset: Int): Long? {
        val words = lines.getOrNull(line)?.words.orEmpty()
        return (words.lastOrNull { it.from <= offset } ?: words.firstOrNull())?.startMs
    }

    private inline fun lastStarted(size: Int, ms: Long, start: (Int) -> Long): Int {
        var low = 0
        var high = size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (start(mid) <= ms) low = mid + 1 else high = mid
        }
        return low - 1
    }

    companion object {
        const val HOLD_MS = 700L
        private const val LINE_MS = 5_000L
        private const val LETTER_MS = 150L
    }
}
