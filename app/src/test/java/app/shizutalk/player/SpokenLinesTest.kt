package app.shizutalk.player

import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.WordTime
import app.shizutalk.data.WordTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenLinesTest {
    private fun line(speaker: Speaker, vararg words: Triple<String, Long, Long>): Segment {
        var at = 0
        val times = words.map { (w, a, b) -> WordTime(at, at + w.length, a, b).also { at += w.length + 1 } }
        return Segment(maxOf(0, words.first().second - 300), words.last().third + 300, speaker, words.joinToString(" ") { it.first }, WordTimes.encode(times))
    }

    private fun said(lines: List<Segment>, ms: Long): List<String> = SpokenLines(lines).at(ms).map { s ->
        val text = lines[s.line].text
        s.word?.let { text.substring(it.from, it.to) } ?: "[$text]"
    }

    private val call = listOf(
        line(Speaker.THEM, Triple("Hi", 1_000, 1_200), Triple("Dana.", 1_200, 1_600), Triple("Listen,", 2_000, 2_400), Triple("so", 4_000, 4_200)),
        line(Speaker.ME, Triple("Yes?", 4_400, 4_800)),
    )

    @Test fun theWordBeingSaidIsMarked() {
        assertEquals(emptyList<String>(), said(call, 999))
        assertEquals(listOf("Hi"), said(call, 1_000))
        assertEquals(listOf("Hi"), said(call, 1_199))
        assertEquals(listOf("Dana."), said(call, 1_200))
        assertEquals(listOf("Yes?"), said(call, 4_500))
    }

    @Test fun theLastWordStaysUntilTheNextOne() {
        assertEquals(listOf("Dana."), said(call, 1_900))
        assertEquals(listOf("Listen,"), said(call, 2_000))
    }

    @Test fun nothingIsMarkedInALongPause() {
        assertEquals(listOf("Listen,"), said(call, 2_400 + SpokenLines.HOLD_MS - 1))
        assertEquals(emptyList<String>(), said(call, 2_400 + SpokenLines.HOLD_MS))
        assertEquals(emptyList<String>(), said(call, 3_999))
        assertEquals(listOf("so"), said(call, 4_000))
    }

    @Test fun theOtherSidesWordEndsTheWait() {
        assertEquals(listOf("so"), said(call, 4_399))
        assertEquals(listOf("Yes?"), said(call, 4_400))
        assertEquals(listOf("Yes?"), said(call, 5_000))
        assertEquals(emptyList<String>(), said(call, 6_000))
    }

    @Test fun theNextLineEndsTheWait() {
        val lines = listOf(
            line(Speaker.THEM, Triple("pay?", 1_000, 1_100)),
            line(Speaker.ME, Triple("It", 1_800, 1_900)),
        )
        assertEquals(listOf("pay?"), said(lines, 1_499))
        assertEquals(emptyList<String>(), said(lines, lines[1].startMs))
        assertEquals(listOf("It"), said(lines, 1_800))
    }

    @Test fun bothSidesAreMarkedWhenTheyTalkAtOnce() {
        val lines = listOf(
            line(Speaker.THEM, Triple("one", 1_000, 1_500), Triple("two", 1_500, 2_000), Triple("three", 2_000, 2_500)),
            line(Speaker.ME, Triple("wait", 1_600, 1_900)),
        )
        assertEquals(setOf("two", "wait"), said(lines, 1_700).toSet())
        assertEquals(listOf("two"), said(lines, 1_950))
        assertEquals(listOf("three"), said(lines, 2_100))
    }

    @Test fun aLineWithoutWordTimesIsMarkedWhole() {
        val old = listOf(Segment(0, 3_000, Speaker.THEM, "Hello there"), Segment(2_700, 5_000, Speaker.ME, "Hi"), Segment(9_000, 9_500, Speaker.THEM, "Bye"))
        assertEquals(listOf("[Hello there]"), said(old, 1_000))
        assertEquals(listOf("[Hi]"), said(old, 2_800))
        assertEquals(listOf("[Hi]"), said(old, 4_999))
        assertEquals(emptyList<String>(), said(old, 5_000))
        assertEquals(listOf("[Bye]"), said(old, 9_100))
    }

    @Test fun aShortLineThatLastsUntilTheEndOfTheCallIsNotMarkedAllTheWay() {
        val lines = call + Segment(10_000, 600_000, Speaker.ME, "Bye.")
        assertEquals(listOf("[Bye.]"), said(lines, 10_100))
        assertEquals(listOf("[Bye.]"), said(lines, 14_000))
        assertEquals(emptyList<String>(), said(lines, 17_000))
        assertEquals(emptyList<String>(), said(lines, 300_000))
    }

    @Test fun anAddedLineInsideALongOneShowsBoth() {
        val lines = call + Segment(1_100, 9_000, Speaker.ME, "Added")
        assertEquals(setOf("Hi", "[Added]"), said(lines, 1_150).toSet())
        assertEquals(setOf("Yes?", "[Added]"), said(lines, 4_500).toSet())
        assertEquals(listOf("[Added]"), said(lines, 6_000))
    }

    @Test fun linesOutOfOrderAreFound() {
        assertEquals(said(call, 1_300), said(call.reversed(), 1_300))
        assertEquals(said(call, 4_500), said(call.reversed(), 4_500))
    }

    @Test fun aTouchedWordPlaysFromItsStart() {
        val lines = SpokenLines(call)
        assertEquals(1_000L, lines.startAt(0, 0))
        assertEquals(1_000L, lines.startAt(0, 2))
        assertEquals(1_200L, lines.startAt(0, 3))
        assertEquals(1_200L, lines.startAt(0, 7))
        assertEquals(4_000L, lines.startAt(0, 500))
        assertNull(SpokenLines(listOf(Segment(0, 1, Speaker.ME, "old"))).startAt(0, 1))
        assertNull(lines.startAt(7, 0))
    }

    @Test fun aLongCallIsLookedUpQuickly() {
        val lines = List(600) { i ->
            line(if (i % 2 == 0) Speaker.ME else Speaker.THEM, *Array(15) { w -> Triple("word$w", i * 6_000L + w * 380, i * 6_000L + w * 380 + 380) })
        }
        val spoken = SpokenLines(lines)
        val started = System.nanoTime()
        var found = 0
        for (ms in 0L until 3_600_000L step 16) found += spoken.at(ms).size
        val each = (System.nanoTime() - started) / 225_000
        assertTrue("$found words, $each ns each", found > 200_000 && each < 20_000)
        assertEquals(emptyList<Spoken>(), SpokenLines(emptyList()).at(5))
    }
}
