package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ShareNamesTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val at = 1_796_558_580_000L

    private fun call(name: String? = null, number: String? = null, custom: String? = null) =
        CallRecord(id = "c1", startedAt = at, name = name, number = number, customName = custom, audioFile = "c1.ogg")

    private fun assertAscii(name: String) {
        assertTrue(name, name.all { it.code in 0x20..0x7e })
        assertTrue(name, name.none { it in "\\/:*?\"<>|" })
    }

    @Test
    fun latinNameIsKept() {
        assertEquals("ShizuTalk 2026-12-06 12-03 Dana Cohen", ShareNames.base(call("Dana Cohen", "+972501234567"), utc))
    }

    @Test
    fun hebrewNameFallsBackToNumber() {
        val name = ShareNames.base(call("דנה כהן", "+972 50-123-4567"), utc)
        assertEquals("ShizuTalk 2026-12-06 12-03 +972501234567", name)
        assertAscii(name)
    }

    @Test
    fun arabicNameFallsBackToNumber() {
        val name = ShareNames.base(call("محمد علي", "0501234567"), utc)
        assertEquals("ShizuTalk 2026-12-06 12-03 0501234567", name)
        assertAscii(name)
    }

    @Test
    fun mixedScriptNameIsNotHalfKept() {
        assertNull(ShareNames.person("Dana כהן"))
    }

    @Test
    fun emojiAreDropped() {
        assertEquals("Mom", ShareNames.person("Mom ❤\uFE0F"))
        assertEquals("Team A", ShareNames.person("🚀 Team\u200D A 👩\u200D💻"))
        assertNull(ShareNames.person("😀😀"))
        val name = ShareNames.base(call("😀", "+15550100"), utc)
        assertEquals("ShizuTalk 2026-12-06 12-03 +15550100", name)
        assertAscii(name)
    }

    @Test
    fun accentsAndBidiMarksAreCleaned() {
        assertEquals("Jose Muller", ShareNames.person("José Müller"))
        assertEquals("Soren Strasse", ShareNames.person("Søren Straße"))
        assertEquals("Dana", ShareNames.person("\u200FDana\u202C"))
    }

    @Test
    fun unsafeCharactersBecomeSpaces() {
        assertEquals("a b c d", ShareNames.person("a/b\\c:d"))
        assertEquals("Bob (work)", ShareNames.person("  Bob   (work) "))
        assertNull(ShareNames.person("???"))
    }

    @Test
    fun longNamesAreCut() {
        val person = ShareNames.person("A".repeat(80))!!
        assertEquals(40, person.length)
    }

    @Test
    fun noNameAndNoNumberGivesDateOnly() {
        assertEquals("ShizuTalk 2026-12-06 12-03", ShareNames.base(call(), utc))
        assertEquals("ShizuTalk 2026-12-06 12-03", ShareNames.base(call("שיחה", null), utc))
    }

    @Test
    fun customNameWins() {
        assertEquals("ShizuTalk 2026-12-06 12-03 Landlord", ShareNames.base(call("דנה", "050", custom = "Landlord"), utc))
    }

    @Test
    fun numbersAreNormalised() {
        assertEquals("+972501234567", ShareNames.number(" +972 (50) 123-4567"))
        assertEquals("0501234567", ShareNames.number("٠٥٠١٢٣٤٥٦٧"))
        assertNull(ShareNames.number("private"))
        assertNull(ShareNames.number(null))
    }

    @Test
    fun sharedFilesReportTheirAudioType() {
        assertEquals("audio/ogg", AudioFiles.audioType("ShizuTalk 2026-12-06 12-03.ogg"))
        assertEquals("audio/mp4", AudioFiles.audioType("ShizuTalk 2026-12-06 12-03 Dana.m4a"))
        assertEquals("audio/mpeg", AudioFiles.audioType("x.MP3"))
        assertNull(AudioFiles.audioType("update.apk"))
    }
}
