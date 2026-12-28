package app.shizutalk.transcription

import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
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
}
