package app.shizutalk.transcription

import app.shizutalk.data.Segment

object TranscriptMerge {
    const val JOIN_GAP_MS = 2_500L

    fun merge(vararg sides: List<Segment>): List<Segment> {
        val ordered = sides.flatMap { it }.filter { it.text.isNotBlank() }.sortedWith(compareBy({ it.startMs }, { it.endMs }))
        val out = ArrayList<Segment>(ordered.size)
        for (s in ordered) {
            val last = out.lastOrNull()
            if (last != null && last.speaker == s.speaker && s.startMs - last.endMs <= JOIN_GAP_MS) {
                out[out.size - 1] = last.copy(endMs = maxOf(last.endMs, s.endMs), text = last.text + " " + s.text.trim())
            } else {
                out.add(s.copy(text = s.text.trim()))
            }
        }
        return out
    }
}
