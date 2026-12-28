package app.shizutalk.search

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallSearchTest {
    private fun call(
        id: String,
        name: String? = null,
        number: String? = null,
        summary: String? = null,
        headline: String? = null,
        folder: String? = null,
        durationMs: Long = 60_000,
        startedAt: Long = 1_000,
        direction: Direction = Direction.INCOMING,
    ) = CallRecord(id = id, startedAt = startedAt, durationMs = durationMs, endedAt = startedAt + durationMs, name = name, number = number, audioFile = "$id.ogg", summary = summary, headline = headline, folderId = folder, direction = direction)

    private fun transcript(vararg lines: Pair<Speaker, String>) = Transcript(
        packId = "p", language = "en", createdAt = 0,
        segments = lines.mapIndexed { i, (speaker, text) -> Segment(i * 5_000L, i * 5_000L + 4_000, speaker, text) },
    )

    @Test fun normalizerFoldsCaseAccentsAndPunctuation() {
        assertEquals("cafe olé".replace("é", "e"), TextNorm.normalize("Café, Olé!").text)
        assertEquals("hello world", TextNorm.normalize("  Hello...   WORLD  ").text)
    }

    @Test fun normalizerStripsNiqqudAndFinalLetters() {
        assertEquals("שלומ", TextNorm.normalize("שָׁלוֹם").text)
        assertEquals("דמיונ", TextNorm.normalize("דמיון").text)
        assertEquals("ציפס", TextNorm.normalize("צ'יפס").text)
    }

    @Test fun originMapsBackToSource() {
        val n = TextNorm.normalize("Dr. Cohen")
        assertEquals("dr cohen", n.text)
        assertEquals(4, n.origin[n.text.indexOf('c')])
    }

    @Test fun everyTermMustMatchSomewhere() {
        val doc = CallDoc.of(call("a", name = "Moshe", summary = "Plumber visit on Tuesday"), transcript(Speaker.THEM to "I can come at ten"), null)
        assertTrue(CallSearch.matches(doc, TextNorm.terms("moshe tuesday")))
        assertTrue(CallSearch.matches(doc, TextNorm.terms("come TEN")))
        assertFalse(CallSearch.matches(doc, TextNorm.terms("moshe friday")))
    }

    @Test fun hebrewMatchesWithoutFinalsOrNiqqud() {
        val doc = CallDoc.of(call("a"), transcript(Speaker.ME to "הכתובת היא רחוב הגפן, דמיון"), null)
        assertTrue(CallSearch.matches(doc, TextNorm.terms("דמיון")))
        assertTrue(CallSearch.matches(doc, TextNorm.terms("דמיונ")))
        assertTrue(CallSearch.matches(doc, TextNorm.terms("הַגֶּפֶן")))
    }

    @Test fun transcriptHitPointsAtTheLineAndHighlights() {
        val doc = CallDoc.of(call("a", summary = "About the leak"), transcript(Speaker.ME to "Hi there", Speaker.THEM to "The leak is under the sink"), null)
        val hit = CallSearch.hit(doc, TextNorm.terms("sink"))
        assertEquals(FieldKind.TRANSCRIPT, hit.kind)
        assertEquals(5_000L, hit.startMs)
        assertEquals(Speaker.THEM, hit.speaker)
        val r = hit.ranges.single()
        assertEquals("sink", hit.text.substring(r.first, r.last + 1))
    }

    @Test fun numberMatchesByDigits() {
        val doc = CallDoc.of(call("a", number = "+972 54-123-4567"), null, null)
        assertTrue(CallSearch.matches(doc, TextNorm.terms("0541234567".drop(1))))
        assertTrue(CallSearch.matches(doc, TextNorm.terms("1234567")))
        assertFalse(CallSearch.matches(doc, TextNorm.terms("99")))
    }

    @Test fun categoryNameIsSearchable() {
        val doc = CallDoc.of(call("a", folder = "f1"), null, "Family")
        assertTrue(CallSearch.matches(doc, TextNorm.terms("fam")))
        assertEquals(FieldKind.CATEGORY, CallSearch.hit(doc, TextNorm.terms("fam")).kind)
    }

    @Test fun longLineSnippetCentresOnTheMatch() {
        val words = (1..80).joinToString(" ") { "word$it" }
        val doc = CallDoc.of(call("a"), transcript(Speaker.ME to "$words target $words"), null)
        val hit = CallSearch.hit(doc, TextNorm.terms("target"))
        assertTrue(hit.text.startsWith("…"))
        val r = hit.ranges.single()
        assertEquals("target", hit.text.substring(r.first, r.last + 1))
    }

    @Test fun filtersNarrowByLengthDateCategoryDirectionAndContact() {
        val c = call("a", number = "050-555-0122", folder = "f1", durationMs = 3 * 60_000, startedAt = 10_000, direction = Direction.OUTGOING)
        assertTrue(SearchFilters(minMs = 60_000, maxMs = 5 * 60_000).accepts(c))
        assertFalse(SearchFilters(minMs = 4 * 60_000).accepts(c))
        assertTrue(SearchFilters(fromMs = 5_000, toMs = 20_000).accepts(c))
        assertFalse(SearchFilters(fromMs = 11_000).accepts(c))
        assertFalse(SearchFilters(category = "f2").accepts(c))
        assertFalse(SearchFilters(direction = Direction.INCOMING).accepts(c))
        assertTrue(SearchFilters(contact = "0505550122").accepts(c))
    }
}
