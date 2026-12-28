package app.shizutalk.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp3QualityTest {
    private val mpeg1 = setOf(32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)

    @Test
    fun mp3BitratesAreValidMpegRates() {
        for (ch in 1..2) for (q in 0..2) {
            assertTrue(AudioQuality.bitrate(AudioQuality.MP3, ch, q) / 1000 in mpeg1)
        }
        assertEquals(96_000, AudioQuality.bitrate(AudioQuality.MP3, 2, AudioQuality.STANDARD))
    }

    @Test
    fun mp3IsCapturedAsHighQualityOpus() {
        assertEquals(AudioQuality.OPUS, AudioQuality.captureFormat(AudioQuality.MP3))
        assertEquals(AudioQuality.HIGH, AudioQuality.captureQuality(AudioQuality.MP3, AudioQuality.SMALL))
        assertEquals(AudioQuality.AAC, AudioQuality.captureFormat(AudioQuality.AAC))
        assertEquals(AudioQuality.SMALL, AudioQuality.captureQuality(AudioQuality.OPUS, AudioQuality.SMALL))
    }

    @Test
    fun extensionsAndTypesMatch() {
        for (f in AudioQuality.FORMATS) assertEquals(f, AudioQuality.ofExtension(AudioQuality.extension(f)))
        assertEquals("audio/mpeg", AudioQuality.mime("mp3"))
        assertEquals("audio/mp4", AudioQuality.mime("M4A"))
        assertEquals("audio/ogg", AudioQuality.mime("ogg"))
    }

    @Test
    fun unknownStoredFormatFallsBackToOpus() {
        assertEquals(AudioQuality.OPUS, AudioQuality.normalize(null))
        assertEquals(AudioQuality.OPUS, AudioQuality.normalize("flac"))
        assertEquals(AudioQuality.MP3, AudioQuality.normalize("mp3"))
    }
}
