package app.shizutalk.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EncodeTest {
    private class Collect : AudioSink {
        val out = ArrayList<Short>()
        override fun write(pcm: ShortArray, frames: Int) { for (i in 0 until frames) out.add(pcm[i]) }
        override fun finish(): Boolean = true
    }

    @Test
    fun resamplingKeepsLengthAcrossChunks() {
        val sink = Collect()
        val r = Encode.Resampling(sink, 44_100, 48_000, 1)
        val chunk = ShortArray(441) { 1000 }
        repeat(100) { r.write(chunk, chunk.size) }
        val expected = 44_100 * 48_000 / 44_100
        assertTrue(Math.abs(sink.out.size - expected) <= 2)
        assertTrue(sink.out.all { it.toInt() == 1000 })
    }

    @Test
    fun resamplingInterpolatesBetweenChunks() {
        val sink = Collect()
        val r = Encode.Resampling(sink, 2, 4, 1)
        r.write(shortArrayOf(0, 100), 2)
        r.write(shortArrayOf(200, 300), 2)
        assertEquals(listOf<Short>(0, 50, 100, 150, 200, 250), sink.out)
    }

    @Test
    fun bothSidesAreMixedIntoOneChannel() {
        val sink = Collect()
        val d = Encode.Downmix(sink, 2)
        d.write(shortArrayOf(10_000, 0, 0, 10_000, 30_000, 30_000), 3)
        assertEquals(listOf<Short>(7070, 7070, 32767), sink.out)
    }

    @Test
    fun conversionMustKeepMostOfTheCall() {
        assertTrue(Formats.plausible(59_500, 60_000))
        assertFalse(Formats.plausible(30_000, 60_000))
        assertFalse(Formats.plausible(null, 60_000))
        assertTrue(Formats.plausible(900, 1_000))
    }

    @Test
    fun conversionIsCheckedWithinOnePercent() {
        assertFalse(Formats.plausible(54_000, 60_000))
        assertFalse(Formats.plausible(3_500_000, 3_600_000))
        assertTrue(Formats.plausible(3_570_000, 3_600_000))
        assertTrue(Formats.plausible(9_800, 10_000))
        assertFalse(Formats.plausible(9_000, 10_000))
        assertTrue(Formats.plausible(57_500, 60_000, slack = 0.05))
    }
}
