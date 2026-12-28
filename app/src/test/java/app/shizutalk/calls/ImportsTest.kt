package app.shizutalk.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class ImportsTest {
    @Test
    fun phoneNumbersAreFoundInFileNames() {
        assertEquals("0541234567", Imports.number("Call 054-123-4567 2024"))
        assertEquals("+972541234567", Imports.number("+972 54 123 4567"))
        assertNull(Imports.number("Meeting 2024 12 01"))
        assertNull(Imports.number("Voice 001"))
    }

    @Test
    fun shizuTalkFileNamesGiveDateAndName() {
        val utc = TimeZone.getTimeZone("UTC")
        val (at, who) = Imports.ours("2026-12-01 14.05 Dana Clinic", utc)!!
        assertEquals(1796133900000L, at)
        assertEquals("Dana Clinic", who)
        assertNull(Imports.ours("Recording 2026-12-01", utc))
    }

    @Test
    fun onlyEditableFormatsAreKeptAsTheyAre() {
        assertEquals("mp3", Imports.storedExtension("mp3", "audio/mpeg"))
        assertEquals("m4a", Imports.storedExtension("m4a", "audio/mp4a-latm"))
        assertEquals("ogg", Imports.storedExtension("opus", "audio/opus"))
        assertNull(Imports.storedExtension("ogg", "audio/vorbis"))
        assertNull(Imports.storedExtension("wav", "audio/raw"))
        assertNull(Imports.storedExtension("amr", "audio/3gpp"))
    }

    @Test
    fun idsSkipTakenSeconds() {
        val taken = mutableSetOf<String>()
        val first = Imports.uniqueId(1_000_000L) { it in taken }
        taken += first
        val second = Imports.uniqueId(1_000_000L) { it in taken }
        assertEquals(true, first != second)
        assertEquals(true, second.endsWith("-i"))
    }

    @Test
    fun fileTimesInSecondsBecomeMilliseconds() {
        assertEquals(1767225600000L, Imports.millis(1767225600L))
        assertEquals(1767225660000L, Imports.millis(1767225660000L))
        assertEquals(0L, Imports.millis(0L))
    }

    @Test
    fun metadataDatesNeedToBeSensible() {
        assertEquals(1700000000000L, Imports.parseMetadataDate("20231114T221320.000Z"))
        assertNull(Imports.parseMetadataDate("19040101T000000.000Z"))
        assertNull(Imports.parseMetadataDate(""))
    }

    @Test
    fun unreliableMetadataFallsBackToContent() {
        assertEquals(false, Imports.reliable(-1, 1_700_000_000_000))
        assertEquals(false, Imports.reliable(1000, 0))
        assertEquals(true, Imports.reliable(1000, 1_700_000_000_000))
        val a = java.io.File.createTempFile("imp", ".mp3").apply { writeBytes(ByteArray(200_000) { (it % 251).toByte() }) }
        val b = java.io.File.createTempFile("imp", ".mp3").apply { writeBytes(ByteArray(200_000) { (it % 241).toByte() }) }
        val c = java.io.File.createTempFile("imp", ".mp3").apply { writeBytes(a.readBytes()) }
        try {
            assertEquals(Imports.contentKey("x.mp3", a), Imports.contentKey("x.mp3", c))
            org.junit.Assert.assertNotEquals(Imports.contentKey("x.mp3", a), Imports.contentKey("x.mp3", b))
            val small = java.io.File.createTempFile("imp", ".mp3").apply { writeBytes(ByteArray(10) { it.toByte() }) }
            org.junit.Assert.assertTrue(Imports.contentKey("s.mp3", small).startsWith("s.mp3|10|h:"))
            small.delete()
        } finally {
            a.delete(); b.delete(); c.delete()
        }
    }
}
