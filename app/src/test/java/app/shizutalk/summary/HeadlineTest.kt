package app.shizutalk.summary

import app.shizutalk.data.CallRecord
import app.shizutalk.data.JobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadlineTest {
    @Test fun keepsAPlainHeadline() {
        assertEquals("Plumber visit Tuesday 10am", SummaryPrompt.headline("Plumber visit Tuesday 10am"))
    }

    @Test fun stripsLabelsQuotesMarkersAndPeriod() {
        assertEquals("Booking a dentist checkup", SummaryPrompt.headline("Description: \"Booking a dentist checkup.\""))
        assertEquals("Booking a dentist checkup", SummaryPrompt.headline("• Booking a dentist checkup"))
        assertEquals("Booking a dentist checkup", SummaryPrompt.headline("  \n**Booking   a dentist checkup**\nextra line"))
        assertEquals("קביעת תור לרופא שיניים", SummaryPrompt.headline("״קביעת תור לרופא שיניים.״"))
    }

    @Test fun keepsHebrewAbbreviations() {
        assertEquals("תיקון נזילה ב-350 ש\"ח", SummaryPrompt.headline("תיקון נזילה ב-350 ש\"ח"))
    }

    @Test fun rejectsEmptyAndNone() {
        assertNull(SummaryPrompt.headline(""))
        assertNull(SummaryPrompt.headline("  \n "))
        assertNull(SummaryPrompt.headline("NONE"))
        assertNull(SummaryPrompt.headline("\"\""))
    }

    @Test fun capsLongTextAtAWord() {
        val long = "A very long description of a call that goes on and on about many different things at once"
        val out = SummaryPrompt.headline(long)!!
        assertTrue(out.length <= SummaryPrompt.HEADLINE_MAX + 1)
        assertTrue(out.endsWith("…"))
        assertTrue(long.startsWith(out.removeSuffix("…")))
        assertFalse(out.removeSuffix("…").endsWith(" "))
    }

    @Test fun fallsBackToTheFirstSentence() {
        val summary = "Booking a dentist checkup. They talked about the time.\n• Monday at 9:30\n\n☐ Call back on Friday"
        assertEquals("Booking a dentist checkup", SummaryPrompt.fallbackHeadline(summary))
    }

    @Test fun fallbackSkipsTasksAndBullets() {
        assertEquals("Monday at 9:30", SummaryPrompt.fallbackHeadline("☐ Pay the bill\n• Monday at 9:30"))
        assertNull(SummaryPrompt.fallbackHeadline("☐ Pay the bill"))
        assertNull(SummaryPrompt.fallbackHeadline(""))
    }

    @Test fun summaryBodyDropsTasks() {
        assertEquals("Booking.\n• Monday", SummaryPrompt.summaryBody("Booking.\n• Monday\n\n☐ Call back"))
    }

    @Test fun needsHeadlineOnlyForSummarizedCallsWithoutOne() {
        val call = CallRecord(id = "a", startedAt = 1, audioFile = "a.ogg", summary = "Booking.", summaryState = JobState.DONE)
        assertTrue(call.needsHeadline)
        assertFalse(call.copy(headline = "Booking").needsHeadline)
        assertFalse(call.copy(headline = "").needsHeadline)
        assertFalse(call.copy(headlineEdited = true).needsHeadline)
        assertFalse(call.copy(summaryState = JobState.RUNNING).needsHeadline)
        assertFalse(call.copy(summary = null).needsHeadline)
    }

    @Test fun headlinePromptNamesTheLanguage() {
        assertTrue(SummaryPrompt.headlineSystem("Hebrew").contains("Write the description in Hebrew"))
        assertTrue(SummaryPrompt.headlineSystem(null).contains("same language as the summary"))
    }
}
