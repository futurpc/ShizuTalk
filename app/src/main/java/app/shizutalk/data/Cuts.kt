package app.shizutalk.data

object Cuts {
    fun keepSegments(segments: List<Segment>, startMs: Long, endMs: Long): List<Segment> = segments.mapNotNull { s ->
        val a = maxOf(s.startMs, startMs)
        val b = minOf(s.endMs, endMs)
        if (b <= a) null else s.copy(startMs = a - startMs, endMs = b - startMs)
    }

    fun removeSegments(segments: List<Segment>, startMs: Long, endMs: Long): List<Segment> {
        val cut = endMs - startMs
        return segments.mapNotNull { s ->
            val a = if (s.startMs < startMs) s.startMs else maxOf(s.startMs, endMs) - cut
            val b = if (s.endMs <= startMs) s.endMs else maxOf(s.endMs, endMs) - cut
            val kept = (minOf(s.endMs, startMs) - s.startMs).coerceAtLeast(0) + (s.endMs - maxOf(s.startMs, endMs)).coerceAtLeast(0)
            if (kept <= 0 || b <= a) null else s.copy(startMs = a, endMs = b)
        }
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
