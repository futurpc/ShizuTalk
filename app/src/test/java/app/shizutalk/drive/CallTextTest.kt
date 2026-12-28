package app.shizutalk.drive

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Bidi

class CallTextTest {
    private val at = 1_796_738_700_000L

    private fun call(name: String? = "Dana Levi", number: String? = "+15550100", summary: String? = "Dana confirmed the parcel arrives on Monday.\n☐ Be home before noon") = CallRecord(
        id = "20261208-140500",
        startedAt = at,
        endedAt = at + 225_000,
        durationMs = 225_000,
        number = number,
        name = name,
        direction = Direction.INCOMING,
        audioFile = "20261208-140500.ogg",
        transcript = JobState.DONE,
        summary = summary,
        summaryState = if (summary != null) JobState.DONE else JobState.NONE,
        headline = "Parcel on Monday",
        folderId = "f1",
    )

    private fun transcript(vararg lines: Segment) = Transcript("en", "en", lines.toList(), 1L)

    private val english = transcript(
        Segment(0, 3000, Speaker.ME, "Hi Dana, it's me."),
        Segment(3200, 7000, Speaker.THEM, "Hi! Your parcel arrives on Monday."),
        Segment(7900, 9000, Speaker.ME, "Great, I'll be home."),
    )

    @Test
    fun anEnglishCallReadsAsPlainText() {
        val text = CallText.render(call(), english, "Work", Samples.english())
        assertEquals(
            """
            Dana Levi
            +15550100
            Parcel on Monday
            Incoming call
            8 Dec 2026, 14:05
            Duration: 3:45
            Category: Work

            Summary
            Dana confirmed the parcel arrives on Monday.
            • Be home before noon

            Transcript
            [0:00] Me: Hi Dana, it's me.
            [0:03] Dana Levi: Hi! Your parcel arrives on Monday.
            [0:07] Me: Great, I'll be home.

            """.trimIndent(),
            text,
        )
    }

    private val hebrewCall = call(name = "דנה לוי", number = "+972501234567", summary = "דנה אישרה שהחבילה מגיעה ביום שני.\n☐ להיות בבית לפני הצהריים")
        .copy(headline = "חבילה ביום שני")

    private val hebrew = transcript(
        Segment(0, 3000, Speaker.ME, "היי דנה, זה אני."),
        Segment(3200, 7000, Speaker.THEM, "היי! החבילה שלך מגיעה ביום שני."),
        Segment(7900, 9000, Speaker.ME, "מעולה, אהיה בבית."),
    )

    @Test
    fun aHebrewCallReadsAsPlainText() {
        val text = CallText.render(hebrewCall, hebrew, "עבודה", Samples.hebrew())
        assertEquals(
            """
            דנה לוי
            +972501234567
            חבילה ביום שני
            שיחה נכנסת
            8 בדצמבר 2026, 14:05
            משך: 3:45
            קטגוריה: עבודה

            סיכום
            דנה אישרה שהחבילה מגיעה ביום שני.
            • להיות בבית לפני הצהריים

            תמליל
            [0:00] אני: היי דנה, זה אני.
            [0:03] דנה לוי: היי! החבילה שלך מגיעה ביום שני.
            [0:07] אני: מעולה, אהיה בבית.

            """.trimIndent(),
            text,
        )
    }

    @Test
    fun hebrewLinesStartRightToLeftWithoutControlCharacters() {
        val text = CallText.render(hebrewCall, hebrew, "עבודה", Samples.hebrew())
        assertFalse(text.any { it in "\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069" })
        val lines = text.lines().filter { it.isNotBlank() }
        lines.filterNot { it.startsWith("+") }.forEach { line ->
            assertFalse(line, Bidi(line, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight())
        }
        val number = lines.single { it.startsWith("+") }
        assertTrue(Bidi(number, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).isLeftToRight)
    }

    @Test
    fun theFileIsUtf8WithAByteOrderMark() {
        val bytes = CallText.encode(hebrewCall, hebrew, null, Samples.hebrew())
        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.copyOf(3))
        assertEquals("\uFEFF" + CallText.render(hebrewCall, hebrew, null, Samples.hebrew()), bytes.decodeToString())
    }

    @Test
    fun withoutASummaryOnlyTheTranscriptFollows() {
        val text = CallText.render(call(summary = null), english, null, Samples.english())
        assertFalse(text.contains("Summary"))
        assertFalse(text.contains("Category"))
        assertTrue(text.contains("8 Dec 2026, 14:05\nDuration: 3:45\n\nTranscript\n[0:00] Me: Hi Dana, it's me.\n"))
    }

    @Test
    fun withoutATranscriptOnlyTheSummaryFollows() {
        val text = CallText.render(call(), null, null, Samples.english())
        assertFalse(text.contains("Transcript"))
        assertTrue(text.endsWith("Summary\nDana confirmed the parcel arrives on Monday.\n• Be home before noon\n"))
        assertEquals(text, CallText.render(call(), transcript(), null, Samples.english()))
    }

    @Test
    fun speakersAreLabelledAsTheCallScreenShowsThem() {
        val lines = transcript(
            Segment(0, 1000, Speaker.ME, "Hello."),
            Segment(1000, 2000, Speaker.THEM, "Hi."),
            Segment(65_000, 66_000, Speaker.UNKNOWN, "Both talking."),
            Segment(3_725_000, 3_726_000, Speaker.THEM, "Bye."),
        )
        val withName = CallText.render(call(), lines, null, Samples.english())
        assertTrue(withName.endsWith("[0:00] Me: Hello.\n[0:01] Dana Levi: Hi.\n[1:05] Both talking.\n[1:02:05] Dana Levi: Bye.\n"))

        val noName = CallText.render(call(name = null), lines, null, Samples.english())
        assertTrue(noName.startsWith("+15550100\nParcel on Monday\n"))
        assertTrue(noName.contains("[0:01] Caller: Hi.\n"))

        val renamed = CallText.render(call().copy(customName = "Courier"), lines, null, Samples.english())
        assertTrue(renamed.startsWith("Courier\n+15550100\n"))
        assertTrue(renamed.contains("[0:01] Dana Levi: Hi.\n"))
    }

    @Test
    fun eachSegmentStaysOnOneLine() {
        val text = CallText.render(call(summary = null), transcript(Segment(0, 1000, Speaker.ME, "First line\nsecond line\r\n  third"), Segment(1000, 2000, Speaker.THEM, "   ")), null, Samples.english())
        assertTrue(text.endsWith("Transcript\n[0:00] Me: First line second line third\n"))
    }

    @Test
    fun importedAndUnknownCallsSayWhatTheCallScreenSays() {
        val imported = call().copy(imported = true, importKey = "k", direction = Direction.OUTGOING)
        assertTrue(CallText.render(imported, null, null, Samples.english()).contains("\nImported recording\n"))
        assertTrue(CallText.render(call().copy(direction = Direction.OUTGOING), null, null, Samples.english()).contains("\nOutgoing call\n"))
        val unknown = call().copy(direction = Direction.UNKNOWN, durationMs = 0, headline = null)
        assertTrue(CallText.render(unknown, null, null, Samples.english()).startsWith("Dana Levi\n+15550100\nCall\n8 Dec 2026, 14:05\n\nSummary\n"))
    }

    @Test
    fun onlyCallsWithATranscriptOrSummaryWantAFile() {
        assertTrue(CallText.wanted(call(), null))
        assertTrue(CallText.wanted(call(summary = null), english))
        assertFalse(CallText.wanted(call(summary = null), null))
        assertFalse(CallText.wanted(call(summary = "  "), transcript()))
        assertFalse(CallText.wanted(call(summary = null), transcript(Segment(0, 1, Speaker.ME, " "))))
    }

    @Test
    fun aFileSavedOnThePhoneIsNamedAndFiledLikeTheOneInDrive() {
        val c = call()
        val name = DriveBackup.textName(c)
        assertTrue(name.endsWith(" Dana Levi.txt"))
        assertEquals(DriveBackup.metaName(c).removeSuffix(".json") + ".txt", name)
        assertEquals("Work", DriveBackup.category(c, listOf(Folder("f0", "Home", 1L), Folder("f1", "Work", 2L))))
        assertEquals(null, DriveBackup.category(c, listOf(Folder("f0", "Home", 1L))))
        assertEquals(null, DriveBackup.category(c.copy(folderId = null), listOf(Folder("f1", "Work", 2L))))
    }

    @Test
    fun checkboxesInASummaryBecomeBullets() {
        assertEquals("Plan\n• Call back\n• Send the form\nDone", CallText.plainSummary("Plan\n☐ Call back\n  ☐Send the form\nDone"))
    }
}
