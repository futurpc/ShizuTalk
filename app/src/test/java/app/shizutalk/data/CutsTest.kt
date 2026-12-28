package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CutsTest {
    private fun seg(a: Long, b: Long, text: String = "$a") = Segment(a, b, Speaker.ME, text)

    private val call = listOf(seg(0, 4_000), seg(6_000, 10_000), seg(18_000, 24_000), seg(30_000, 35_000))

    @Test fun keepDropsOutsideClampsAndShifts() {
        val out = Cuts.keepSegments(call, 8_000, 20_000)
        assertEquals(listOf(seg(0, 2_000, "6000"), seg(10_000, 12_000, "18000")), out)
    }

    @Test fun keepWholeCallChangesNothing() {
        assertEquals(call, Cuts.keepSegments(call, 0, 40_000))
    }

    @Test fun removeShiftsLaterLines() {
        val out = Cuts.removeSegments(call, 11_000, 17_000)
        assertEquals(listOf(seg(0, 4_000), seg(6_000, 10_000), seg(12_000, 18_000, "18000"), seg(24_000, 29_000, "30000")), out)
    }

    @Test fun removeDropsLinesInsideAndClampsOverlaps() {
        val out = Cuts.removeSegments(call, 8_000, 20_000)
        assertEquals(listOf(seg(0, 4_000), seg(6_000, 8_000, "6000"), seg(8_000, 12_000, "18000"), seg(18_000, 23_000, "30000")), out)
    }

    @Test fun removeKeepsALineThatSpansTheCut() {
        val out = Cuts.removeSegments(listOf(seg(1_000, 9_000)), 3_000, 5_000)
        assertEquals(listOf(seg(1_000, 7_000, "1000")), out)
    }

    @Test fun removeDropsALineFullyInside() {
        assertEquals(emptyList<Segment>(), Cuts.removeSegments(listOf(seg(3_000, 5_000)), 3_000, 5_000))
    }

    @Test fun fallbackPointMoves() {
        assertEquals(-1L, Cuts.keepFallback(-1, 5_000, 9_000))
        assertEquals(0L, Cuts.keepFallback(2_000, 5_000, 9_000))
        assertEquals(1_000L, Cuts.keepFallback(6_000, 5_000, 9_000))
        assertEquals(-1L, Cuts.keepFallback(9_000, 5_000, 9_000))
        assertEquals(2_000L, Cuts.removeFallback(2_000, 5_000, 9_000))
        assertEquals(5_000L, Cuts.removeFallback(6_000, 5_000, 9_000))
        assertEquals(6_000L, Cuts.removeFallback(10_000, 5_000, 9_000))
        assertEquals(-1L, Cuts.removeFallback(-1, 5_000, 9_000))
    }

    @Test fun removeRangesSkipEmptyParts() {
        assertEquals(listOf(9_000L to Long.MAX_VALUE), Cuts.removeRanges(0, 9_000))
        assertEquals(listOf(0L to 5_000L, 9_000L to Long.MAX_VALUE), Cuts.removeRanges(5_000, 9_000))
    }
}
