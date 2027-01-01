package app.shizutalk.data

object Cuts {
    fun keepSegments(segments: List<Segment>, startMs: Long, endMs: Long): List<Segment> = moved(segments) { from, to ->
        val a = maxOf(from, startMs)
        val b = minOf(to, endMs)
        if (b <= a) null else a - startMs to b - startMs
    }

    fun removeSegments(segments: List<Segment>, startMs: Long, endMs: Long): List<Segment> {
        val cut = endMs - startMs
        return moved(segments) { from, to ->
            val a = if (from < startMs) from else maxOf(from, endMs) - cut
            val b = if (to <= startMs) to else maxOf(to, endMs) - cut
            val kept = (minOf(to, startMs) - from).coerceAtLeast(0) + (to - maxOf(from, endMs)).coerceAtLeast(0)
            if (kept <= 0 || b <= a) null else a to b
        }
    }

    private fun moved(segments: List<Segment>, move: (Long, Long) -> Pair<Long, Long>?): List<Segment> = segments.mapNotNull { s ->
        move(s.startMs, s.endMs)?.let { (a, b) -> s.copy(startMs = a, endMs = b, words = WordTimes.move(s, move)) }
    }

    fun keepFallback(fellBackAtMs: Long, startMs: Long, endMs: Long): Long = when {
        fellBackAtMs < 0 || fellBackAtMs >= endMs -> -1
        fellBackAtMs <= startMs -> 0
        else -> fellBackAtMs - startMs
    }

    fun removeFallback(fellBackAtMs: Long, startMs: Long, endMs: Long): Long = when {
        fellBackAtMs < 0 -> -1
        fellBackAtMs < startMs -> fellBackAtMs
        fellBackAtMs < endMs -> startMs
        else -> fellBackAtMs - (endMs - startMs)
    }

    fun keepRanges(startMs: Long, endMs: Long): List<Pair<Long, Long>> = listOf(startMs to endMs)

    fun removeRanges(startMs: Long, endMs: Long): List<Pair<Long, Long>> =
        listOf(0L to startMs, endMs to Long.MAX_VALUE).filter { it.second > it.first }
}
