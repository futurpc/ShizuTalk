package app.shizutalk.transcription

import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.WordTimes
import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptMergeTest {
    @Test fun interleavesTheTwoSidesByTime() {
        val me = listOf(Segment(0, 2000, Speaker.ME, "Hi, it's Dana."), Segment(9000, 11000, Speaker.ME, "Tuesday works."))
        val them = listOf(Segment(3000, 8000, Speaker.THEM, "Hello! Can we meet Tuesday?"))
        val merged = TranscriptMerge.merge(me, them)
        assertEquals(listOf(Speaker.ME, Speaker.THEM, Speaker.ME), merged.map { it.speaker })
        assertEquals("Tuesday works.", merged[2].text)
    }

    @Test fun joinsOnePersonsPiecesIntoOneTurn() {
        val me = listOf(Segment(0, 2000, Speaker.ME, "So"), Segment(3000, 5000, Speaker.ME, "about the invoice"))
        val merged = TranscriptMerge.merge(me, emptyList())
        assertEquals(1, merged.size)
        assertEquals("So about the invoice", merged[0].text)
        assertEquals(5000L, merged[0].endMs)
    }

    @Test fun keepsALongPauseAsANewTurn() {
        val me = listOf(Segment(0, 2000, Speaker.ME, "One."), Segment(2000 + TranscriptMerge.JOIN_GAP_MS + 1, 9000, Speaker.ME, "Two."))
        assertEquals(2, TranscriptMerge.merge(me).size)
    }

    @Test fun dropsBlankPieces() {
        assertEquals(0, TranscriptMerge.merge(listOf(Segment(0, 10, Speaker.THEM, "  "))).size)
    }

    private fun line(from: Double, words: Int, name: String) = (0 until words).map { TimedWords.Word("$name$it", from + it * 0.4, from + it * 0.4 + 0.3, false) }

    private fun segments(words: List<TimedWords.Word>, other: List<TimedWords.Word>, speaker: Speaker) =
        TimedWords.pieces(words, 20L * SpeechEngine.RATE, TimedWords.starts(other)).map { Segment(it.from * 1000 / SpeechEngine.RATE, it.to * 1000 / SpeechEngine.RATE, speaker, it.text, WordTimes.encode(it.words)) }

    @Test fun aLineSplitWhereTheOtherSideStartsIsJoinedAgainWhenTheGateDropsThatLine() {
        val mine = line(1.0, 15, "w")
        val theirs = line(3.5, 1, "hm")
        val raw = TranscriptMerge.merge(segments(mine, theirs, Speaker.ME), segments(theirs, mine, Speaker.THEM))
        assertEquals(listOf(Speaker.ME, Speaker.THEM, Speaker.ME), raw.map { it.speaker })
        val kept = SpeechGate.clean(raw) { if (it.speaker == Speaker.THEM) 0f else 30f }
        assertEquals(listOf(Speaker.ME, Speaker.ME), kept.map { it.speaker })
        val shown = TranscriptMerge.shown(raw, kept)
        assertEquals(listOf(Speaker.ME), shown.segments.map { it.speaker })
        assertEquals((0 until 15).joinToString(" ") { "w$it" }, shown.segments[0].text)
        assertEquals((0 until 15).map { "w$it" to 1_000L + it * 400 }, spoken(shown.segments[0]))
        assertEquals(listOf(Speaker.THEM), shown.dropped.map { it.speaker })
    }

    @Test fun aLineSplitWhereTheOtherSideStartsStaysSplitWhenThatLineIsShown() {
        val mine = line(1.0, 15, "w")
        val theirs = line(3.5, 2, "yes")
        val raw = TranscriptMerge.merge(segments(mine, theirs, Speaker.ME), segments(theirs, mine, Speaker.THEM))
        val shown = TranscriptMerge.shown(raw, SpeechGate.clean(raw) { 30f })
        assertEquals(listOf(Speaker.ME, Speaker.THEM, Speaker.ME), shown.segments.map { it.speaker })
        assertEquals(emptyList<Segment>(), shown.dropped)
        assertEquals((0 until 15).map { "w$it" to 1_000L + it * 400 }, spoken(shown.segments[0]) + spoken(shown.segments[2]))
        assertEquals(listOf("yes0" to 3_500L, "yes1" to 3_900L), spoken(shown.segments[1]))
    }

    private fun spoken(s: Segment) = WordTimes.of(s).map { s.text.substring(it.from, it.to) to it.startMs }
}
