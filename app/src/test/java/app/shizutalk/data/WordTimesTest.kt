package app.shizutalk.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordTimesTest {
    private fun timed(text: String, startMs: Long = 1_000, stepMs: Long = 400, lengthMs: Long = 300, speaker: Speaker = Speaker.THEM): Segment {
        var at = 0
        val words = text.split(' ').mapIndexed { i, w ->
            WordTime(at, at + w.length, startMs + i * stepMs, startMs + i * stepMs + lengthMs).also { at += w.length + 1 }
        }
        return Segment(startMs - 300, words.last().endMs + 300, speaker, text, WordTimes.encode(words))
    }

    private fun Segment.spoken(): List<Pair<String, Long>> = WordTimes.of(this).map { text.substring(it.from, it.to) to it.startMs }

    private fun edited(s: Segment, text: String): List<Pair<String, Long>> = s.copy(text = text, words = WordTimes.edit(s, text)).spoken()

    @Test fun wordsComeBackAsTheyWere() {
        val words = listOf(WordTime(0, 2, 720, 1_000), WordTime(3, 8, 1_000, 1_400), WordTime(9, 13, 3_120, 3_480))
        val code = WordTimes.encode(words)
        assertEquals("2,72 5,28,40 4,212,36", code)
        assertEquals(words, WordTimes.decode(code, "Hi there Dana"))
    }

    @Test fun wordsWithoutASpaceBetweenThem() {
        val words = listOf(WordTime(0, 2, 500, 900), WordTime(2, 3, 900, 1_000), WordTime(4, 6, 1_200, 1_500))
        val code = WordTimes.encode(words)
        assertEquals(words, WordTimes.decode(code, "今日は 雨だ"))
    }

    @Test fun wordsWithNoTimeAreSkipped() {
        val words = listOf(WordTime(4, 7, 500, 900), WordTime(12, 15, 2_000, 2_100))
        assertEquals(words, WordTimes.decode(WordTimes.encode(words), "one two and thr"))
    }

    @Test fun aLineTakesFewBytes() {
        val s = timed(List(1_000) { "word$it" }.joinToString(" "), stepMs = 400, lengthMs = 400)
        assertTrue(s.words!!.length < s.text.length)
    }

    @Test fun timesThatDoNotFitTheTextAreDropped() {
        val code = WordTimes.encode(listOf(WordTime(0, 2, 720, 1_000), WordTime(3, 8, 1_000, 1_400)))
        assertEquals(2, WordTimes.decode(code, "Hi there").size)
        for (text in listOf("", "Hi", "Hi ther", "Hello there", "H there ab", "Hi the re")) assertEquals(text, emptyList<WordTime>(), WordTimes.decode(code, text))
    }

    @Test fun brokenTimesAreDropped() {
        for (code in listOf(null, "", " ", "x", "2", "2,", "2,7", "2,-7,9", "2,7,-9", "0,7,9", "-1:2,7,9", "1:2,7,9", "2,7,9,", "2,7,9 x", "99999999999,1,1", "2,99999999999,1")) {
            val words = WordTimes.decode(code, "Hi there")
            assertTrue("$code $words", words.isEmpty() || code == "2,7,9,")
        }
    }

    @Test fun joinedLinesKeepEveryWord() {
        val a = timed("So about", 1_000)
        val b = timed("the invoice", 4_000).copy(text = "  the invoice ", words = null)
        val c = timed("from May", 6_000)
        val line = WordTimes.join(listOf(a, b, c))
        assertEquals("So about the invoice from May", line.text)
        assertEquals(listOf("So" to 1_000L, "about" to 1_400L, "from" to 6_000L, "May" to 6_400L), line.spoken())
        assertEquals(a.startMs, line.startMs)
        assertEquals(c.endMs, line.endMs)
    }

    @Test fun aLineWithNoTimesStaysWithoutThem() {
        assertNull(WordTimes.join(listOf(Segment(0, 1, Speaker.ME, "a"), Segment(2, 3, Speaker.ME, "b"))).words)
    }

    @Test fun aCorrectedWordTakesTheTimeOfTheOldOne() {
        val s = timed("can you come on Tuesday at ten")
        val out = edited(s, "can you come on Thursday at ten")
        assertEquals(listOf("can", "you", "come", "on", "Thursday", "at", "ten"), out.map { it.first })
        assertEquals(s.spoken().map { it.second }, out.map { it.second })
    }

    @Test fun twoCorrectionsInOneLineKeepTheWordsBetween() {
        val s = timed("can yuo come on Tuesdy at ten")
        val out = edited(s, "can you come on Tuesday at ten")
        assertEquals(s.spoken().map { it.second }, out.map { it.second })
        assertEquals("you", out[1].first)
        assertEquals("Tuesday", out[4].first)
    }

    @Test fun anAddedWordHasNoTimeAndTheOthersKeepTheirs() {
        val s = timed("can you come on Tuesday")
        val out = edited(s, "can you please come on Tuesday")
        assertEquals(s.spoken(), out)
    }

    @Test fun aDeletedWordLeavesTheOthersRight() {
        val s = timed("can you come on on Tuesday at ten")
        assertEquals(s.spoken().filterIndexed { i, _ -> i != 4 }.map { it.first }, edited(s, "can you come on Tuesday at ten").map { it.first })
        val out = edited(s, "you come on on Tuesday at ten")
        assertEquals(s.spoken().drop(1), out)
    }

    @Test fun severalWordsWrittenAsOneAreMarkedTogether() {
        val s = timed("the price is twenty five dollars a month")
        val out = edited(s, "the price is 25 dollars a month")
        assertEquals("25" to s.spoken()[3].second, out[3])
        assertEquals("dollars" to s.spoken()[5].second, out[4])
    }

    @Test fun punctuationAndCapitalsDoNotMoveAnything() {
        val s = timed("hello there how are you")
        val out = edited(s, "Hello there, how are you?")
        assertEquals(listOf("Hello", "there,", "how", "are", "you?"), out.map { it.first })
        assertEquals(s.spoken().map { it.second }, out.map { it.second })
    }

    @Test fun aRewrittenLineFallsBackToTheWholeLine() {
        val s = timed("can you come on Tuesday at ten")
        assertNull(WordTimes.edit(s, "please call me back when you can"))
        assertNull(WordTimes.edit(s, "can you send the whole list to my brother before the weekend starts"))
        assertNull(WordTimes.edit(timed("Tuesdy"), "Tuesday"))
    }

    @Test fun aLongAdditionIsNotMarkedWithTheWordBesideIt() {
        val s = timed("can you come on Tuesdy at ten in the morning or later if that is better for you")
        val out = edited(s, "can you come on Tuesday or any other day next week at ten in the morning or later if that is better for you")
        assertFalse(out.any { it.first.contains("other") })
        assertEquals("at" to s.spoken()[5].second, out[4])
    }

    @Test fun hebrewEditsKeepTheOtherWords() {
        val s = timed("אני אגיע מחר בשעה עשר")
        val out = edited(s, "אני אגיע מחר בשעה אחת")
        assertEquals(listOf("אני", "אגיע", "מחר", "בשעה", "אחת"), out.map { it.first })
        assertEquals(s.spoken().map { it.second }, out.map { it.second })
    }

    @Test fun anEditInATextWithoutSpacesFallsBackToTheWholeLine() {
        val words = listOf(WordTime(0, 2, 500, 900), WordTime(2, 3, 900, 1_000))
        val s = Segment(200, 1_300, Speaker.ME, "今日は", WordTimes.encode(words))
        assertNull(WordTimes.edit(s, "昨日は"))
    }

    @Test fun aVeryLongLineIsEditedQuickly() {
        val s = timed(List(6_000) { "w$it" }.joinToString(" "))
        val text = s.text.replace("w7 ", "x7 ").replace("w5990 ", "x5990 ")
        val started = System.nanoTime()
        val out = edited(s, text)
        assertEquals(6_000, out.size)
        assertEquals(s.spoken().map { it.second }, out.map { it.second })
        assertEquals("x5990", out[5_990].first)
        assertNull(WordTimes.edit(s, List(6_000) { "other$it" }.joinToString(" ")))
        assertEquals("w3" to s.spoken()[3].second, out[3])
        assertEquals("w5999", out.last().first)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }

    @Test fun manySmallEditsNeverMoveAWordToAnotherTime() {
        val random = kotlin.random.Random(7)
        repeat(400) {
            val words = List(random.nextInt(8, 60)) { i -> "w$i" }
            val s = timed(words.joinToString(" "))
            val changed = words.toMutableList()
            repeat(random.nextInt(1, 4)) {
                val at = random.nextInt(changed.size)
                when (random.nextInt(3)) {
                    0 -> changed[at] = "new"
                    1 -> changed.removeAt(at)
                    else -> changed.add(at, "extra")
                }
            }
            val out = edited(s, changed.joinToString(" "))
            val times = s.spoken().toMap()
            for ((word, start) in out) if (word in times) assertEquals(word, times[word], start)
            assertTrue(out.map { it.first }.filter { it in times }.containsAll(changed.filter { it in times }))
            assertEquals(out.map { it.second }.sorted(), out.map { it.second })
        }
    }

    @Serializable
    private data class OldSegment(val startMs: Long, val endMs: Long, val speaker: Speaker, val text: String)

    @Serializable
    private data class OldTranscript(
        val packId: String, val language: String, val segments: List<OldSegment>, val createdAt: Long, val edited: Boolean = false,
        val editedAt: Long = 0, val silent: Boolean = false, val dropped: List<OldSegment> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    @Test fun theVersionBeforeOpensANewTranscript() {
        val t = Transcript("p", "en", listOf(timed("can you come"), timed("yes", 9_000, speaker = Speaker.ME)), 5, dropped = listOf(timed("hm")))
        val old = json.decodeFromString<OldTranscript>(json.encodeToString(Transcript.serializer(), t))
        assertEquals(t.segments.map { OldSegment(it.startMs, it.endMs, it.speaker, it.text) }, old.segments)
        assertEquals(t, json.decodeFromString<Transcript>(json.encodeToString(Transcript.serializer(), t)))
    }

    @Test fun anOldTranscriptIsSavedAsItWas() {
        val old = """{"packId":"p","language":"en","segments":[{"startMs":0,"endMs":1,"speaker":"ME","text":"hi"}],"createdAt":5}"""
        val t = json.decodeFromString<Transcript>(old)
        assertNull(t.segments[0].words)
        assertEquals(emptyList<WordTime>(), WordTimes.of(t.segments[0]))
        assertEquals(old, json.encodeToString(Transcript.serializer(), t))
    }
}
