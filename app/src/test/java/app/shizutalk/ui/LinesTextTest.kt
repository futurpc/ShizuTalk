package app.shizutalk.ui

import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import app.shizutalk.data.TranscriptEdits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LinesTextTest {
    private val lines = listOf(
        Segment(0, 1000, Speaker.ME, "Hi"),
        Segment(1000, 2000, Speaker.THEM, "Hello"),
        Segment(2000, 3000, Speaker.UNKNOWN, "Bye"),
    )
    private val names = { s: Speaker -> when (s) { Speaker.ME -> "Me"; Speaker.THEM -> "Dana"; Speaker.UNKNOWN -> null } }

    @Test fun oneLineIsJustItsText() = assertEquals("Hello", linesText(listOf(lines[1]), names))

    @Test fun severalLinesSayWhoSpoke() = assertEquals("Me: Hi\nDana: Hello\nBye", linesText(lines, names))

    @Test fun severalLinesAreDeletedTogether() {
        val t = Transcript("test", "en", lines, 1L)
        assertEquals(listOf(lines[1]), TranscriptEdits.delete(t, setOf(0, 2), 5L).segments)
        assertSame(t, TranscriptEdits.delete(t, emptySet(), 5L))
        assertSame(t, TranscriptEdits.delete(t, setOf(9), 5L))
    }
}
