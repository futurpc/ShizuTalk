package app.shizutalk.ui

import app.shizutalk.transcription.SpeechPack
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactLanguagePlanTest {
    private fun call(id: String, again: Boolean = false) = PlannedCall(id, SpeechPack.ENGLISH, edited = false, again = again)
    private fun packs(plan: TranscribePlan, asked: Set<String> = emptySet()) =
        contactLanguages(plan, asked = { it in asked }, contact = { if (it == "stranger") null else SpeechPack.RUSSIAN }).calls.map { it.pack }

    @Test
    fun aFirstTranscriptStartsWithTheLanguageOfTheContact() {
        assertEquals(listOf(SpeechPack.RUSSIAN, SpeechPack.ENGLISH), packs(TranscribePlan(listOf(call("known"), call("stranger")))))
    }

    @Test
    fun aCallThatHasATranscriptOrAChosenLanguageKeepsIt() {
        assertEquals(listOf(SpeechPack.ENGLISH, SpeechPack.ENGLISH), packs(TranscribePlan(listOf(call("old", again = true), call("asked"))), asked = setOf("asked")))
    }
}
