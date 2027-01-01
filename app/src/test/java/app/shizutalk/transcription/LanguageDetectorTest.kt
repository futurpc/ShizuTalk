package app.shizutalk.transcription

import app.shizutalk.transcription.LanguageDetector.Span
import app.shizutalk.transcription.LanguageDetector.Vote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageDetectorTest {
    private val en = SpeechPack.ENGLISH
    private val ru = SpeechPack.RUSSIAN
    private val he = SpeechPack.HEBREW

    @Test
    fun aShortCallIsHeardWhole() {
        assertEquals(listOf(Span(0, 20_000)), LanguageDetector.spans(20_000))
    }

    @Test
    fun theGreetingOfALongerCallIsSkipped() {
        assertEquals(listOf(Span(8_000, 53_000)), LanguageDetector.spans(60_000))
    }

    @Test
    fun aLongCallIsHeardInFourPlacesInsideTheCall() {
        val spans = LanguageDetector.spans(3_600_000)
        assertEquals(4, spans.size)
        assertEquals(8_000, spans.first().fromMs)
        assertTrue(spans.zipWithNext().all { (a, b) -> a.toMs <= b.fromMs })
        assertTrue(spans.last().toMs <= 3_600_000)
    }

    @Test
    fun theLanguageMostPlacesAgreeOnWins() {
        assertEquals(ru, LanguageDetector.winner(listOf(Vote(ru, 0.95f), Vote(en, 0.6f), Vote(ru, 0.9f)))?.pack)
    }

    @Test
    fun aPlaceInAnotherLanguageDoesNotOutweighTheRest() {
        assertEquals(he, LanguageDetector.winner(listOf(Vote(he, 0.9f), Vote(en, 0.004f)))?.pack)
    }

    @Test
    fun anUnsureOrMixedCallHasNoDetectedLanguage() {
        assertNull(LanguageDetector.winner(emptyList()))
        assertNull(LanguageDetector.winner(listOf(Vote(en, 0.2f), Vote(en, 0.3f))))
        assertNull(LanguageDetector.winner(listOf(Vote(en, 0.9f), Vote(ru, 0.9f))))
    }
}
