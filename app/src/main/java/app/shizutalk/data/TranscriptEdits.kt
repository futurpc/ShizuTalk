package app.shizutalk.data

object TranscriptEdits {
    fun replace(t: Transcript, index: Int, text: String, speaker: Speaker, now: Long): Transcript {
        val old = t.segments.getOrNull(index) ?: return t
        val clean = text.trim()
        if (clean.isEmpty()) return delete(t, index, now)
        if (clean == old.text && speaker == old.speaker) return t
        val segments = t.segments.toMutableList().also { it[index] = old.copy(text = clean, speaker = speaker) }
        return t.copy(segments = segments, edited = true, editedAt = now)
    }

    fun delete(t: Transcript, index: Int, now: Long): Transcript = delete(t, setOf(index), now)

    fun delete(t: Transcript, indexes: Set<Int>, now: Long): Transcript {
        if (indexes.none { it in t.segments.indices }) return t
        return t.copy(segments = t.segments.filterIndexed { i, _ -> i !in indexes }, edited = true, editedAt = now)
    }

    fun insertAfter(t: Transcript, index: Int, text: String, speaker: Speaker, now: Long, durationMs: Long = 0): Transcript {
        if (index !in t.segments.indices) return t
        val clean = text.trim()
        if (clean.isEmpty()) return t
        val (start, end) = slotAfter(t.segments, index, durationMs)
        val segments = t.segments.toMutableList().also { it.add(index + 1, Segment(start, end, speaker, clean)) }
        return t.copy(segments = segments, edited = true, editedAt = now)
    }

    fun slotAfter(segments: List<Segment>, index: Int, durationMs: Long = 0): Pair<Long, Long> {
        val above = segments[index]
        val next = segments.getOrNull(index + 1)
        if (next == null) {
            val start = maxOf(above.endMs, above.startMs + 1)
            return start to maxOf(start + 1, durationMs)
        }
        val start = if (next.startMs - above.startMs >= 2) above.endMs.coerceIn(above.startMs + 1, next.startMs - 1) else above.startMs
        return start to maxOf(start + 1, next.startMs)
    }

    data class Slot(val index: Int, val startMs: Long, val endMs: Long)

    fun slotAt(segments: List<Segment>, atMs: Long, durationMs: Long = 0): Slot {
        val start = if (durationMs > 0) atMs.coerceIn(0, durationMs - 1) else atMs.coerceAtLeast(0)
        val index = segments.indexOfFirst { it.startMs > start }.takeIf { it >= 0 } ?: segments.size
        val end = segments.getOrNull(index)?.startMs ?: maxOf(start + 1, durationMs)
        return Slot(index, start, end)
    }

    fun insertAt(t: Transcript, atMs: Long, text: String, speaker: Speaker, now: Long, durationMs: Long = 0): Transcript {
        val clean = text.trim()
        if (clean.isEmpty()) return t
        val slot = slotAt(t.segments, atMs, durationMs)
        val segments = t.segments.toMutableList().also { it.add(slot.index, Segment(slot.startMs, slot.endMs, speaker, clean)) }
        return t.copy(segments = segments, edited = true, editedAt = now)
    }

    fun speakerAt(segments: List<Segment>, index: Int, split: Boolean): Speaker {
        val near = segments.getOrNull(index - 1) ?: segments.getOrNull(index)
        val guess = near?.let { nextSpeaker(it.speaker) } ?: Speaker.UNKNOWN
        return if (split && guess == Speaker.UNKNOWN) Speaker.THEM else guess
    }

    fun nextSpeaker(above: Speaker): Speaker = when (above) {
        Speaker.ME -> Speaker.THEM
        Speaker.THEM -> Speaker.ME
        Speaker.UNKNOWN -> Speaker.UNKNOWN
    }

    fun undo(current: Transcript?, before: Transcript, after: Transcript): Transcript? = before.takeIf { current == after }

    fun summaryOutdated(t: Transcript?, summary: String?, summaryAt: Long): Boolean =
        summary != null && t != null && t.edited && t.editedAt > summaryAt
}
