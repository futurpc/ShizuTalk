package app.shizutalk.transcription

import org.junit.Assert.assertEquals
import org.junit.Test

class MissedCallsTest {
    private val hour = 3600_000L
    private val now = 1000 * hour

    @Test
    fun callsOfTheLastDayAreTranscribed() {
        assertEquals(now - 24 * hour, Speech.missedSince(now, 0L))
        assertEquals(now - 24 * hour, Speech.missedSince(now, now - hour))
    }

    @Test
    fun callsSinceTheModelWasRemovedAreTranscribed() {
        assertEquals(now - 72 * hour, Speech.missedSince(now, now - 72 * hour))
    }
}
