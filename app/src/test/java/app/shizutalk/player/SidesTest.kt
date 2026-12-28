package app.shizutalk.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

class SidesTest {
    private fun stereo(vararg samples: Int): ByteBuffer {
        val b = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach { b.putShort(it.toShort()) }
        b.flip()
        return b
    }

    private fun run(input: ByteBuffer, mix: Boolean, l: Float, r: Float): List<Int> {
        val out = ByteBuffer.allocate(input.remaining()).order(ByteOrder.nativeOrder())
        SidesProcessor.process(input, out, mix, l, r)
        out.flip()
        return List(out.remaining() / 2) { out.short.toInt() }
    }

    @Test fun passesThroughWhenOff() {
        assertEquals(listOf(100, -200, 300, 400), run(stereo(100, -200, 300, 400), false, 1f, 1f))
    }

    @Test fun mixesBothSidesIntoBothEars() {
        val out = run(stereo(1000, 0, 0, 2000), true, 1f, 1f)
        assertEquals(listOf(707, 707, 1414, 1414), out)
    }

    @Test fun raisesOneSide() {
        assertEquals(listOf(100, 400), run(stereo(100, 100), false, 1f, 4f))
    }

    @Test fun clampsInsteadOfWrapping() {
        assertEquals(listOf(32767, -32768), run(stereo(20000, -20000), false, 4f, 4f))
    }

    @Test fun gainsRaiseTheQuieterSideOnly() {
        val (l, r) = SideLevels.gains(6f)
        assertEquals(1f, l, 0f)
        assertEquals(10f.pow(6f / 20f), r, 1e-4f)
        val (l2, r2) = SideLevels.gains(-20f)
        assertEquals(10f.pow(12f / 20f), l2, 1e-4f)
        assertEquals(1f, r2, 0f)
        assertEquals(1f to 1f, SideLevels.gains(1f))
        assertEquals(1f to 1f, SideLevels.gains(null))
    }

    @Test fun balanceComparesSpeechNotSilence() {
        val left = FloatArray(400) { if (it % 4 == 0) -20f else -80f }
        val right = FloatArray(400) { if (it % 2 == 0) -32f else -85f }
        assertEquals(12f, SideLevels.balance(left, right)!!, 0.01f)
    }

    @Test fun balanceNeedsSpeechOnBothSides() {
        val left = FloatArray(400) { if (it % 4 == 0) -20f else -80f }
        val right = FloatArray(400) { -90f }
        assertNull(SideLevels.balance(left, right))
    }

    @Test fun mixesStereoCallsUnlessSidesAreKeptApart() {
        assertEquals(true, SidesProcessor.shouldMix(stereo = true, bothEars = true))
        assertEquals(false, SidesProcessor.shouldMix(stereo = true, bothEars = false))
        assertEquals(false, SidesProcessor.shouldMix(stereo = false, bothEars = true))
    }
}
