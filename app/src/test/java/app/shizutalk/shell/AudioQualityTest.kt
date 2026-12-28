package app.shizutalk.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioQualityTest {
    @Test
    fun standardKeepsTodaysBitrates() {
        assertEquals(48_000, AudioQuality.bitrate(AudioQuality.OPUS, 2, AudioQuality.STANDARD))
        assertEquals(32_000, AudioQuality.bitrate(AudioQuality.OPUS, 1, AudioQuality.STANDARD))
        assertEquals(96_000, AudioQuality.bitrate(AudioQuality.AAC, 2, AudioQuality.STANDARD))
        assertEquals(64_000, AudioQuality.bitrate(AudioQuality.AAC, 1, AudioQuality.STANDARD))
    }

    @Test
    fun levelsGrowAndMonoIsSmaller() {
        for (codec in listOf(AudioQuality.OPUS, AudioQuality.AAC)) {
            for (ch in 1..2) {
                val s = AudioQuality.bitrate(codec, ch, AudioQuality.SMALL)
                val m = AudioQuality.bitrate(codec, ch, AudioQuality.STANDARD)
                val h = AudioQuality.bitrate(codec, ch, AudioQuality.HIGH)
                assertTrue(s < m && m < h)
            }
            for (q in 0..2) assertTrue(AudioQuality.bitrate(codec, 1, q) < AudioQuality.bitrate(codec, 2, q))
        }
    }

    @Test
    fun outOfRangeQualityIsClamped() {
        assertEquals(AudioQuality.bitrate(AudioQuality.OPUS, 2, AudioQuality.HIGH), AudioQuality.bitrate(AudioQuality.OPUS, 2, 9))
        assertEquals(AudioQuality.bitrate(AudioQuality.OPUS, 2, AudioQuality.SMALL), AudioQuality.bitrate(AudioQuality.OPUS, 2, -1))
    }

    @Test
    fun chosenFormatIsTriedFirst() {
        assertEquals(listOf(AudioQuality.AAC, AudioQuality.OPUS), AudioQuality.preference(AudioQuality.AAC))
        assertEquals(listOf(AudioQuality.OPUS, AudioQuality.AAC), AudioQuality.preference(AudioQuality.OPUS))
        assertEquals(listOf(AudioQuality.OPUS, AudioQuality.AAC), AudioQuality.preference(null))
    }

    @Test
    fun sizePerHour() {
        assertEquals(22, AudioQuality.mbPerHour(AudioQuality.OPUS, 2, AudioQuality.STANDARD))
        assertEquals(7, AudioQuality.mbPerHour(AudioQuality.OPUS, 1, AudioQuality.SMALL))
    }
}
