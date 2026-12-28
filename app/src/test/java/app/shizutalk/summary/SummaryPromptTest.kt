package app.shizutalk.summary

import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryPromptTest {
    @Test fun namesTheLanguage() {
        assertEquals("Hebrew", SummaryPrompt.languageName("he"))
        assertEquals("Hebrew", SummaryPrompt.languageName("iw"))
        assertEquals("English", SummaryPrompt.languageName("en"))
        assertNull(SummaryPrompt.languageName("auto"))
    }

    @Test fun labelsBothSides() {
        val text = SummaryPrompt.transcriptText(
            listOf(Segment(0, 1, Speaker.ME, "שלום"), Segment(2, 3, Speaker.THEM, "היי")),
            "Dana",
        )
        assertEquals("Me: שלום\nDana: היי", text)
    }

    @Test fun saysWhenSpeakersAreNotMarked() {
        val text = SummaryPrompt.transcriptText(listOf(Segment(0, 1, Speaker.UNKNOWN, "hello there")), "Caller")
        assertTrue(text.startsWith("Transcript (the two speakers are not marked)"))
    }

    @Test fun chunksStayUnderTheLimitAndKeepOrder() {
        val segments = (1..60).map { i -> Segment(i * 1000L, i * 1000L + 500, if (i % 2 == 0) Speaker.ME else Speaker.THEM, "sentence number $i with a few more words") }
        val chunks = SummaryPrompt.chunk(segments, 400, "Caller")
        assertTrue(chunks.size > 1)
        chunks.forEach { assertTrue(SummaryPrompt.transcriptText(it, "Caller").length <= 400) }
        assertEquals(segments, chunks.flatten())
    }

    @Test fun splitsATurnLongerThanAChunk() {
        val long = Segment(0, 1, Speaker.ME, (1..200).joinToString(" ") { "word$it" })
        val chunks = SummaryPrompt.chunk(listOf(long), 300, "Caller")
        assertTrue(chunks.size > 1)
        assertEquals(long.text, chunks.flatten().joinToString(" ") { it.text })
    }

    @Test fun cleansTheAnswer() {
        assertEquals("About the invoice.\n• Due Friday", SummaryPrompt.clean("Summary:\n\nAbout the invoice.\n* Due Friday\n"))
    }

    @Test fun dropsLabelsRepeatedMarkersAndDuplicates() {
        val raw = "Line 1: A leak.\n• • Thursday at ten\n• Follow-ups: send a photo\n• Thursday at ten\n•\n☐ Me: send a photo"
        assertEquals("A leak.\n• Thursday at ten\n• send a photo\n☐ Me: send a photo", SummaryPrompt.clean(raw))
    }

    @Test fun keepsHebrewAndTasks() {
        val raw = "השיחה עוסקת בנזילה.\n\n• משה יגיע ביום שלישי.\n\n☐ דני: לשלוח תמונה."
        assertEquals(raw, SummaryPrompt.clean(raw))
    }

    @Test fun keepsOneSentenceAndAtMostTwoFacts() {
        val raw = "Booked the plumber for the kitchen leak.\n• Tuesday at 10\n• 350 shekels\n• Oak Street 12, Springfield\n• Bring a photo"
        assertEquals("Booked the plumber for the kitchen leak.\n• Tuesday at 10\n• 350 shekels", SummaryPrompt.concise(raw))
    }

    @Test fun dropsALabelBeforeTheFirstSentence() {
        assertEquals("הגעתם למוקד השירות של חנות הספרים.", SummaryPrompt.concise("חנות הספרים: הגעתם למוקד השירות של חנות הספרים."))
        assertEquals("Called to move the appointment.", SummaryPrompt.concise("Dr. Levin clinic: Called to move the appointment."))
    }

    @Test fun keepsAColonThatIsNotALabel() {
        assertEquals("Meeting moved to 15:30 on Sunday.", SummaryPrompt.concise("Meeting moved to 15:30 on Sunday."))
        assertEquals("The caller said one thing clearly: the price went up.", SummaryPrompt.concise("The caller said one thing clearly: the price went up."))
    }

    @Test fun dropsExtraProseAndTasks() {
        val raw = "A quick hello from Mom.\nThey were at the beach.\n☐ Call back"
        assertEquals("A quick hello from Mom.", SummaryPrompt.concise(raw))
    }

    @Test fun usesALeadingBulletAsTheSentence() {
        assertEquals("Left a voicemail about the apartment.", SummaryPrompt.concise("• Left a voicemail about the apartment."))
        assertEquals("", SummaryPrompt.concise("  \n"))
    }

    @Test fun theLocalModelGetsOneSentenceOnly() {
        assertEquals("Booked the plumber for Tuesday.", SummaryPrompt.concise("Booked the plumber for Tuesday.\n• 10:30\n• 350 shekels", SummaryPrompt.maxFacts(local = true)))
        assertEquals(2, SummaryPrompt.maxFacts(local = false))
    }

    @Test fun promptsAskForShortSummariesAndHandleAutomatedLines() {
        listOf(SummaryPrompt.system("Hebrew"), SummaryPrompt.localSystem("Hebrew")).forEach { p ->
            assertTrue(p.contains("at most 15 words"))
            assertTrue(p.contains("automated line"))
            assertTrue(p.contains("Never list menu options"))
            assertTrue(p.contains("Write everything in Hebrew"))
        }
        assertTrue(SummaryPrompt.localSystem(null).contains("Write nothing after the sentence"))
        assertTrue(SummaryPrompt.combineSystem("English", local = true).startsWith(SummaryPrompt.localSystem("English")))
    }
    @Test fun dropsAFillerFactLine() {
        val raw = "התקשרתי לחנות הספרים וביקשתי לברר חשבון, אך זמן ההמתנה הוא כעשרים דקות.\n• ניתן לפנות לאתר האינטרנט."
        assertEquals("התקשרתי לחנות הספרים וביקשתי לברר חשבון, אך זמן ההמתנה הוא כעשרים דקות.", SummaryPrompt.concise(raw, 2, "he"))
        assertEquals("Called the bank.", SummaryPrompt.concise("Called the bank.\n• You can also write to them online", 2, "en"))
    }

    @Test fun keepsHebrewFactsWrittenInWords() {
        val raw = "דני התקשר למשה האינסטלטור בנוגע לנזילה במטבח.\n• יום שלישי בעשר בבוקר\n• רחוב הגפן שתים עשרה, דירה חמש, דמיון"
        assertEquals(raw, SummaryPrompt.concise(raw, 2, "he"))
        assertTrue(SummaryPrompt.isFact("• ביקור בשלישי, שלוש מאות וחמישים שקל", "iw"))
        assertTrue(SummaryPrompt.isFact("• מעבר דירה בראשון לינואר", "he"))
    }

    @Test fun keepsEnglishFactsAndDigits() {
        assertTrue(SummaryPrompt.isFact("• Two hundred dollars per night", "en"))
        assertTrue(SummaryPrompt.isFact("• Contract by email by Thursday", "en"))
        assertTrue(SummaryPrompt.isFact("• Move in January 1", "en"))
        assertTrue(SummaryPrompt.isFact("• Order 48213", "en"))
        assertTrue(SummaryPrompt.isFact("• Rent €900", "en"))
    }

    @Test fun doesNotFilterLanguagesItCannotRead() {
        val raw = "Termin beim Zahnarzt verschoben.\n• Dienstag früh"
        assertEquals(raw, SummaryPrompt.concise(raw, 2, "de"))
        assertEquals(raw, SummaryPrompt.concise(raw, 2, null))
    }

    @Test fun summariesHaveNoTaskStep() {
        assertTrue(!SummaryPrompt.system("English").contains("listed separately"))
    }

    @Test fun plansAreFutureTense() {
        listOf(SummaryPrompt.system("Hebrew"), SummaryPrompt.localSystem("Hebrew")).forEach { p ->
            assertTrue(p.contains("Check the tense of every verb"))
        }
    }

    @Test fun addressAndMoneyLinesNeedANumber() {
        assertFalse(SummaryPrompt.isFact("• דירה ברחוב הגפן", "he"))
        assertFalse(SummaryPrompt.isFact("• Apartment on Main Street", "en"))
        assertFalse(SummaryPrompt.isFact("• Payment in dollars", "en"))
        assertTrue(SummaryPrompt.isFact("• כתובת: רחוב הגפן שתים עשרה, דירה חמש, דמיון", "he"))
        assertTrue(SummaryPrompt.isFact("• Office on 5th Avenue", "en"))
        assertTrue(SummaryPrompt.isFact("• מחיר הביקור: שלושה מאות וחמישים שקל", "he"))
        assertEquals("השארתי הודעה לדנה על הדירה.", SummaryPrompt.concise("השארתי הודעה לדנה על הדירה.\n• דירה ברחוב הגפן", 2, "he"))
    }

    @Test fun factLinesSayWhatTheyAre() {
        val system = SummaryPrompt.system("English")
        assertTrue(system.contains("Never start a line with a bare day, date, time or number"))
        assertTrue(system.contains("keep when, where and how much"))
    }

    @Test fun dropsMenuHoursAndWaitingTimes() {
        val raw = "התקשרתי למוקד חנות הספרים לבירור חשבון ולא חיכיתי לנציג.\n• זמן המתנה משוער: 20 דקות\n• שעות פעילות: ראשון עד חמישי 8:00-17:00"
        assertEquals("התקשרתי למוקד חנות הספרים לבירור חשבון ולא חיכיתי לנציג.", SummaryPrompt.concise(raw, 2, "he"))
        assertEquals("Called the bank's card line.", SummaryPrompt.concise("Called the bank's card line.\n• Opening hours 9 to 5\n• Estimated wait 15 minutes", 2, "en"))
        assertTrue(SummaryPrompt.isMenuNoise("• Business hours Sunday 8:00"))
        assertTrue(!SummaryPrompt.isMenuNoise("• Visit Tuesday 10:00, 350 shekels"))
        assertTrue(!SummaryPrompt.isMenuNoise("• ביקור ביום שלישי בעשר, 350 שקל"))
        assertTrue(!SummaryPrompt.isMenuNoise("• Delivery in two hours"))
    }

    @Test fun keepsALabelledVisitWithItsPrice() {
        val raw = "The plumber will come on Tuesday about the kitchen leak.\n• Visit Tuesday 10:00, 350 shekels\n• Address Oak Street 12, apartment 5, Springfield"
        assertEquals(raw, SummaryPrompt.concise(raw, 2, "en"))
    }

    @Test fun bothPromptsSayWhatHappenedAndUseFutureForPlans() {
        listOf(SummaryPrompt.system("Hebrew"), SummaryPrompt.localSystem("Hebrew")).forEach { p ->
            assertTrue(p.contains("State only what actually happened"))
            assertTrue(p.contains("future tense"))
            assertTrue(p.contains("opening hours"))
            assertTrue(!p.contains("Tuesday"))
        }
    }
}
