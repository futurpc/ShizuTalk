package app.shizutalk.transcription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ResumeTest {
    @Test
    fun aFreshDecodeSkipsNothing() {
        assertEquals(0, Resume.skip(emitted = 0, seen = 0, frames = 960))
        assertEquals(0, Resume.skip(emitted = 5_000, seen = 5_000, frames = 960))
        assertEquals(0, Resume.skip(emitted = 100, seen = 9_000, frames = 960))
    }

    @Test
    fun aResumedDecodeDropsWhatWasAlreadyHandedOver() {
        assertEquals(960, Resume.skip(emitted = 5_000, seen = 0, frames = 960))
        assertEquals(960, Resume.skip(emitted = 5_000, seen = 4_040, frames = 960))
        assertEquals(40, Resume.skip(emitted = 5_000, seen = 4_960, frames = 960))
    }

    @Test
    fun resumingHandsOverEveryFrameExactlyOnce() {
        val sizes = listOf(648) + List(40) { 960 }
        val total = sizes.sum().toLong()
        listOf(0L, 1L, 647L, 648L, 649L, 10_000L, total - 1, total).forEach { stoppedAt ->
            var seen = 0L
            var handed = stoppedAt
            sizes.forEach { frames ->
                val skip = Resume.skip(stoppedAt, seen, frames)
                seen += frames
                handed += frames - skip
            }
            assertEquals("stopped at $stoppedAt", total, handed)
        }
    }

    @Test
    fun theDecoderIsRecreatedAFewTimesThenGivesUp() {
        assertTrue(Resume.again(0))
        assertTrue(Resume.again(Resume.DECODE_RETRIES - 1))
        assertFalse(Resume.again(Resume.DECODE_RETRIES))
        assertTrue(Resume.pauseMs(1) > Resume.pauseMs(0))
    }

    @Test
    fun aDecoderFailureIsUnreadableAudioWhereverItSits() {
        val failed = UnreadableAudio(IllegalStateException("released"))
        assertTrue(Resume.unreadable(failed))
        assertTrue(Resume.unreadable(IOException(failed)))
        assertFalse(Resume.unreadable(IOException("disk")))
        assertFalse(Resume.unreadable(IllegalStateException("model")))
    }

    @Test
    fun onlyAnUnreadableRecordingRetriesTheWholeJob() {
        val failed = UnreadableAudio(IllegalStateException("released"))
        assertEquals(3_000L, Resume.jobWaitMs(1, failed))
        assertEquals(10_000L, Resume.jobWaitMs(2, failed))
        assertNull(Resume.jobWaitMs(3, failed))
        assertNull(Resume.jobWaitMs(1, IOException("No speech model")))
        assertNull(Resume.jobWaitMs(1, OutOfMemoryError()))
    }
}
