package app.shizutalk.data

data class WordTime(val from: Int, val to: Int, val startMs: Long, val endMs: Long)

object WordTimes {
    private const val UNIT_MS = 10L
    private const val MOST_CHANGES = 400
    private val MARKS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK)

    fun encode(words: List<WordTime>): String? {
        if (words.isEmpty()) return null
        val starts = LongArray(words.size)
        words.forEachIndexed { i, w -> starts[i] = maxOf(units(w.startMs), if (i > 0) starts[i - 1] else 0L) }
        return buildString {
            words.forEachIndexed { i, w ->
                val before = words.getOrNull(i - 1)
                if (before != null) append(' ')
                val skip = w.from - (before?.to ?: 0)
                if (skip != usualSkip(before == null)) append(skip).append(':')
                append(w.to - w.from).append(',').append(starts[i] - if (before != null) starts[i - 1] else 0L)
                val lasts = maxOf(units(w.endMs) - starts[i], 1L)
                if (i == words.lastIndex || lasts != starts[i + 1] - starts[i]) append(',').append(lasts)
            }
        }
    }

    fun of(s: Segment): List<WordTime> = decode(s.words, s.text)

    fun decode(code: String?, text: String): List<WordTime> {
        if (code.isNullOrEmpty()) return emptyList()
        val out = ArrayList<WordTime>()
        var at = 0
        var clock = 0L
        var open = false
        for (part in code.splitToSequence(' ')) {
            val colon = part.indexOf(':')
            val skip = if (colon < 0) usualSkip(out.isEmpty()) else part.substring(0, colon).toIntOrNull() ?: return emptyList()
            val fields = part.substring(colon + 1).split(',')
            val length = fields[0].toIntOrNull() ?: return emptyList()
            val step = fields.getOrNull(1)?.toIntOrNull() ?: return emptyList()
            val lasts = if (fields.size > 2) fields[2].toIntOrNull() ?: return emptyList() else 0
            if (skip !in 0..text.length || length !in 1..text.length || step < 0 || lasts < 0) return emptyList()
            val from = at + skip
            at = from + length
            if (at > text.length) return emptyList()
            clock += step
            val start = clock * UNIT_MS
            if (open) out[out.lastIndex] = out.last().copy(endMs = start)
            out += WordTime(from, at, start, start + lasts * UNIT_MS)
            open = fields.size == 2
        }
        return if (open || !fits(out, text)) emptyList() else out
    }

    fun join(parts: List<Segment>): Segment {
        val text = StringBuilder()
        val words = ArrayList<WordTime>()
        for (p in parts) {
            if (text.isNotEmpty()) text.append(' ')
            val shift = text.length - p.text.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            of(p).mapTo(words) { it.shifted(shift) }
            text.append(p.text.trim())
        }
        return parts.first().copy(endMs = parts.maxOf { it.endMs }, text = text.toString(), words = encode(words))
    }

    fun move(s: Segment, move: (Long, Long) -> Pair<Long, Long>?): String? = encode(
        of(s).mapNotNull { w ->
            val (start, end) = move(w.startMs, w.endMs) ?: return@mapNotNull null
            w.copy(startMs = start, endMs = end).takeIf { (end - start) * 2 >= w.endMs - w.startMs }
        },
    )

    fun edit(s: Segment, text: String): String? {
        if (text == s.text) return s.words
        val words = of(s)
        if (words.isEmpty()) return null
        val old = tokens(s.text)
        val new = tokens(text)
        val same = common(old.map { key(s.text, it) }, new.map { key(text, it) })
        if (same.size * 2 < maxOf(old.size, new.size)) return null
        fun said(from: Int, until: Int) = if (from >= until) emptyList() else words.filter { it.from >= old[from].first && it.to <= old[until - 1].last + 1 }
        fun together(said: List<WordTime>, from: Int, until: Int) = WordTime(new[from].first, new[until - 1].last + 1, said.first().startMs, said.maxOf { it.endMs })
        val out = ArrayList<WordTime>()
        var i = 0
        var j = 0
        for ((a, b) in same + (old.size to new.size)) {
            val changed = said(i, a)
            if (changed.isNotEmpty() && b - j in 1..(a - i) * 2 + 1) out += together(changed, j, b)
            if (a < old.size) {
                val kept = said(a, a + 1)
                if (s.text.substring(old[a]) == text.substring(new[b])) {
                    kept.mapTo(out) { it.shifted(new[b].first - old[a].first) }
                } else if (kept.isNotEmpty()) {
                    out += together(kept, b, b + 1)
                }
            }
            i = a + 1
            j = b + 1
        }
        return encode(out)
    }

    private fun units(ms: Long): Long = (ms + UNIT_MS / 2) / UNIT_MS

    private fun usualSkip(first: Boolean): Int = if (first) 0 else 1

    private fun WordTime.shifted(by: Int) = copy(from = from + by, to = to + by)

    private fun fits(words: List<WordTime>, text: String): Boolean = words.indices.all { i ->
        val w = words[i]
        !text[w.from].isWhitespace() && !text[w.to - 1].isWhitespace() &&
            (w.from == 0 || text[w.from - 1].isWhitespace() || words.getOrNull(i - 1)?.to == w.from) &&
            (w.to == text.length || text[w.to].isWhitespace() || words.getOrNull(i + 1)?.from == w.to)
    }

    private fun tokens(text: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        var from = -1
        for (i in 0..text.length) {
            val inside = i < text.length && !Character.isWhitespace(text[i])
            if (inside && from < 0) from = i
            if (!inside && from >= 0) {
                out += from until i
                from = -1
            }
        }
        return out
    }

    private fun key(text: String, token: IntRange): String {
        val word = text.substring(token)
        return word.filter { it.isLetterOrDigit() || it.isSurrogate() || it.category in MARKS }.lowercase().ifEmpty { word }
    }

    private fun common(a: List<String>, b: List<String>): List<Pair<Int, Int>> {
        val most = minOf(a.size + b.size, MOST_CHANGES)
        val mid = most + 1
        val reach = IntArray(2 * most + 3)
        val steps = ArrayList<IntArray>()
        for (d in 0..most) {
            steps += reach.copyOf()
            for (k in -d..d step 2) {
                var x = if (down(reach, mid, k, d)) reach[mid + k + 1] else reach[mid + k - 1] + 1
                while (x < a.size && x - k < b.size && a[x] == b[x - k]) x++
                reach[mid + k] = x
                if (x >= a.size && x - k >= b.size) return matches(steps, mid, a.size, b.size)
            }
        }
        return emptyList()
    }

    private fun matches(steps: List<IntArray>, mid: Int, aSize: Int, bSize: Int): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var x = aSize
        var y = bSize
        for (d in steps.lastIndex downTo 0) {
            val k = x - y
            val before = if (d == 0) 0 else if (down(steps[d], mid, k, d)) k + 1 else k - 1
            val fromX = if (d == 0) 0 else steps[d][mid + before]
            while (x > fromX && y > fromX - before) out += --x to --y
            x = fromX
            y = fromX - before
        }
        return out.asReversed()
    }

    private fun down(reach: IntArray, mid: Int, k: Int, d: Int) = k == -d || k != d && reach[mid + k - 1] < reach[mid + k + 1]
}
