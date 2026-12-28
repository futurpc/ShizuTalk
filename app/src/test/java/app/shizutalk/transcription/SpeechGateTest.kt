package app.shizutalk.transcription

import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class SpeechGateTest {
    private fun seg(from: Long, to: Long, text: String, speaker: Speaker = Speaker.ME) = Segment(from, to, speaker, text)

    private fun energyDb(vararg spans: Pair<Int, Float>): FloatArray {
        val out = ArrayList<Float>()
        for ((frames, db) in spans) repeat(frames) { out.add(10f.pow(db / 10f)) }
        return out.toFloatArray()
    }

    @Test fun countsWordsInHebrewAndEnglish() {
        assertEquals(3, SpeechGate.words("Hi, it's Dana"))
        assertEquals(4, SpeechGate.words("משה יגיע ביום שלישי."))
        assertEquals(0, SpeechGate.words(" ... "))
    }

    @Test fun recognisesFillersOnly() {
        assertTrue(SpeechGate.isFiller("Uh huh."))
        assertTrue(SpeechGate.isFiller("to"))
        assertTrue(SpeechGate.isFiller("אה"))
        assertFalse(SpeechGate.isFiller("to Tuesday"))
        assertFalse(SpeechGate.isFiller("כן"))
    }

    @Test fun dropsAnIsolatedFiller() {
        val lines = listOf(seg(0, 1000, "to"), seg(20_000, 25_000, "Can we meet on Tuesday at ten?"))
        val out = SpeechGate.clean(lines) { null }
        assertEquals(listOf("Can we meet on Tuesday at ten?"), out.map { it.text })
    }

    @Test fun keepsAFillerInsideAConversation() {
        val lines = listOf(seg(0, 2000, "So the plumber is coming"), seg(2500, 3000, "Uh huh.", Speaker.THEM), seg(3500, 6000, "on Tuesday morning"))
        assertEquals(3, SpeechGate.clean(lines) { null }.size)
    }

    @Test fun clearsACallWithAlmostNoWords() {
        val lines = listOf(seg(0, 4000, "יש הרבה"))
        assertTrue(SpeechGate.clean(lines) { null }.isEmpty())
        assertTrue(SpeechGate.clean(listOf(seg(0, 1000, "to"), seg(5000, 6000, "to"))) { null }.isEmpty())
    }

    @Test fun keepsAShortRealAnswer() {
        val lines = listOf(seg(0, 1500, "Yes, see you then"))
        assertEquals(1, SpeechGate.clean(lines) { 25f }.size)
    }

    @Test fun dropsLinesThatAreNoLouderThanTheNoise() {
        val lines = listOf(seg(0, 3000, "there is a lot here today"), seg(10_000, 14_000, "the visit costs three hundred and fifty"))
        val snr = mapOf(0L to 4f, 10_000L to 22f)
        val out = SpeechGate.clean(lines) { snr[it.startMs] }
        assertEquals(listOf("the visit costs three hundred and fifty"), out.map { it.text })
    }

    @Test fun keepsAQuietButRealLine() {
        val lines = listOf(seg(0, 1500, "תודה רבה לך"))
        assertEquals(1, SpeechGate.clean(lines) { 10.7f }.size)
    }

    @Test fun measuresALineAgainstTheNoiseFloor() {
        val e = energyDb(200 to -70f, 100 to -40f, 200 to -70f)
        val level = SpeechGate.Level(e, e.size)
        assertEquals(-70f, level.floorDb!!, 0.5f)
        assertEquals(30f, level.snrDb(2000, 3000)!!, 0.5f)
        assertEquals(0f, level.snrDb(0, 1500)!!, 0.5f)
    }

    @Test fun digitalSilenceHasNoFloor() {
        val e = FloatArray(300)
        val level = SpeechGate.Level(e, e.size)
        assertNull(level.floorDb)
        assertNull(level.snrDb(0, 1000))
    }

    @Test fun onlyLongerTranscriptsAreSummarized() {
        fun t(vararg texts: String) = Transcript("en", "en", texts.mapIndexed { i, s -> seg(i * 5000L, i * 5000L + 4000, s) }, 0)
        assertFalse(SpeechGate.summarizable(t("Hello?", "Hello, can you hear me?")))
        assertTrue(SpeechGate.summarizable(t("Hi Moshe, the sink is leaking again", "I can come on Tuesday at ten")))
    }

    @Test fun aShortCallKeepsTwoRealWords() {
        val lines = listOf(seg(500, 1500, "Wrong number"))
        assertEquals(1, SpeechGate.clean(lines, durationMs = 5_000) { 20f }.size)
        assertTrue(SpeechGate.clean(lines, durationMs = 60_000) { 20f }.isEmpty())
        assertTrue(SpeechGate.clean(lines) { 20f }.isEmpty())
    }

    @Test fun languagesWithoutSpacesStillCountWords() {
        assertEquals(2, SpeechGate.words("hello there"))
        assertEquals(3, SpeechGate.words("שלום, מה נשמע"))
        assertTrue(SpeechGate.words("明日の午後三時に会いましょう。") >= SpeechGate.MIN_WORDS)
        assertTrue(SpeechGate.words("明天下午三点见面吧") >= SpeechGate.MIN_WORDS)
        assertTrue(SpeechGate.words("พรุ่งนี้เจอกันตอนบ่ายสาม") >= SpeechGate.MIN_WORDS)
        assertEquals(1, SpeechGate.words("はい"))
    }
}
