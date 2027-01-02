package app.shizutalk.transcription

import app.shizutalk.data.Segment
import app.shizutalk.data.WordTimes

object TranscriptMerge {
    const val JOIN_GAP_MS = 2_500L

    data class Shown(val segments: List<Segment>, val dropped: List<Segment>)

    fun shown(raw: List<Segment>, kept: List<Segment>): Shown {
        val keep = kept.toSet()
        return Shown(merge(kept), raw.filter { it !in keep })
    }

    fun merge(vararg sides: List<Segment>): List<Segment> {
        val ordered = sides.flatMap { it }.filter { it.text.isNotBlank() }.sortedWith(compareBy({ it.startMs }, { it.endMs }))
        val turns = ArrayList<MutableList<Segment>>()
        var end = 0L
        for (s in ordered) {
            val last = turns.lastOrNull()
            if (last != null && last.first().speaker == s.speaker && s.startMs - end <= JOIN_GAP_MS) {
                last += s
                end = maxOf(end, s.endMs)
            } else {
                turns += mutableListOf(s)
                end = s.endMs
            }
        }
        return turns.map(WordTimes::join)
    }
}
