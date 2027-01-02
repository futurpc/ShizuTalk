package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import app.shizutalk.data.TranscriptEdits
import app.shizutalk.transcription.SpeechPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscribePlanTest {
    private fun call(id: String, asked: String? = null, state: JobState = JobState.NONE) =
        CallRecord(id = id, startedAt = 1L, endedAt = 2L, durationMs = 1L, audioFile = "$id.ogg", transcript = state, askedLanguage = asked)

    private fun made(pack: String, lines: Int = 1) = Transcript(pack, pack, List(lines) { Segment(0, 900, Speaker.ME, "a") }, 0)

    @Test fun aCallWithNoTranscriptStartsWithTheLanguageInSettings() {
        assertEquals(SpeechPack.ENGLISH, languageOf(call("a"), null, SpeechPack.ENGLISH))
    }

    @Test fun aCallTranscribedInAnotherLanguageStartsWithThatOne() {
        assertEquals(SpeechPack.HEBREW, languageOf(call("a", state = JobState.DONE), made("he"), SpeechPack.ENGLISH))
        assertEquals(SpeechPack.HEBREW, languageOf(call("a", state = JobState.DONE), made("he", lines = 0), SpeechPack.ENGLISH))
    }

    @Test fun aLanguageChosenForATryThatFailedIsStillTheFirstOne() {
        assertEquals(SpeechPack.SPANISH, languageOf(call("a", asked = "es", state = JobState.FAILED), made("he"), SpeechPack.ENGLISH))
        assertEquals(SpeechPack.SPANISH, languageOf(call("a", asked = "es", state = JobState.FAILED), null, SpeechPack.ENGLISH))
    }

    @Test fun transcriptsOfOldVersionsKeepTheirLanguage() {
        assertEquals(SpeechPack.HEBREW, languageOf(call("a"), made("he-zipformer"), SpeechPack.ENGLISH))
        assertEquals(SpeechPack.ENGLISH, languageOf(call("a"), made("gone"), SpeechPack.ENGLISH))
    }

    @Test fun editedTranscriptsAreKeptApartSoTheyAreNeverReplacedWithoutAsking() {
        val edited = TranscriptEdits.delete(made("en", lines = 2), 0, 5L)
        val transcripts = mapOf("a" to made("en"), "b" to edited, "d" to edited)
        val plan = transcribePlan(listOf("a", "b", "c", "d").map { call(it) }, SpeechPack.ENGLISH, transcripts::get)
        assertEquals(listOf("a", "c"), plan.plain.map { it.id })
        assertEquals(listOf("b", "d"), plan.edited.map { it.id })
        assertTrue(plan.again)
        assertFalse(transcribePlan(listOf(call("c")), SpeechPack.ENGLISH, transcripts::get).again)
    }

    @Test fun severalCallsKeepTheLanguageOfEachOne() {
        val transcripts = mapOf("a" to made("he"), "b" to made("es"), "d" to made("he"))
        val plan = transcribePlan(listOf("a", "b", "c", "d").map { call(it) }, SpeechPack.ENGLISH, transcripts::get)
        assertEquals(listOf(SpeechPack.HEBREW, SpeechPack.SPANISH, SpeechPack.ENGLISH, SpeechPack.HEBREW), plan.calls.map { it.pack })
        assertEquals(listOf(SpeechPack.HEBREW, SpeechPack.SPANISH, SpeechPack.ENGLISH), plan.packs)
    }

    @Test fun onlyDownloadedLanguagesAreOfferedWithTheLikelyOnesFirst() {
        val downloaded = setOf(SpeechPack.HEBREW, SpeechPack.ENGLISH, SpeechPack.RUSSIAN, SpeechPack.UKRAINIAN)
        val byTitle = listOf(SpeechPack.ARABIC, SpeechPack.ENGLISH, SpeechPack.HEBREW, SpeechPack.RUSSIAN, SpeechPack.SPANISH, SpeechPack.UKRAINIAN)
        assertEquals(
            listOf(SpeechPack.HEBREW, SpeechPack.ENGLISH, SpeechPack.RUSSIAN, SpeechPack.UKRAINIAN),
            offeredPacks(listOf(SpeechPack.HEBREW, SpeechPack.SPANISH, SpeechPack.ENGLISH), byTitle) { it in downloaded },
        )
    }
}
