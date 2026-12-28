package app.shizutalk.shell

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilentCallTest {
    private fun SilentCall.run(ms: Long, peak: Int, internet: Boolean): Boolean {
        repeat((ms / 20).toInt()) { next(peak, 20) { internet } }
        return usePlayback
    }

    @Test
    fun aNormalCallNeverSwitches() {
        val call = SilentCall()
        assertFalse(call.run(5_000, 0, false))
        assertFalse(call.run(60_000, 900, false))
        assertFalse(call.run(60_000, 0, false))
    }

    @Test
    fun aSilentWifiCallSwitchesSoon() {
        val call = SilentCall()
        assertFalse(call.run(1_400, 1, true))
        assertTrue(call.run(200, 1, true))
        assertTrue(call.run(600_000, 0, true))
    }

    @Test
    fun theModeCanArriveLate() {
        val call = SilentCall()
        assertFalse(call.run(1_000, 0, false))
        assertTrue(call.run(1_000, 0, true))
    }

    @Test
    fun movingToMobileGoesBackToCallAudio() {
        val call = SilentCall()
        assertTrue(call.run(2_000, 0, true))
        assertFalse(call.run(200, 700, false))
        assertFalse(call.run(5_000, 700, false))
    }

    @Test
    fun movingToWifiSwitchesAfterALongMobileCall() {
        val call = SilentCall()
        assertFalse(call.run(600_000, 700, false))
        assertFalse(call.run(1_000, 700, true))
        assertTrue(call.run(1_600, 0, true))
    }

    @Test
    fun anInternetCallThatRecordsWellIsLeftAlone() {
        val call = SilentCall()
        assertFalse(call.run(4_000, 700, true))
        assertFalse(call.run(600_000, 0, true))
    }

    @Test
    fun oneClickDoesNotEndPlayback() {
        val call = SilentCall()
        assertTrue(call.run(2_000, 0, true))
        call.next(900, 20) { true }
        assertTrue(call.run(1_000, 0, true))
    }

    @Test
    fun theMicrophoneIsTriedAgainOnlyWhileSilent() {
        val silent = MicTries(last = 3)
        var changes = 0
        repeat(60_000 / 20) { if (silent.next(0, 20)) changes++ }
        assertEquals(3, changes)
        val fine = MicTries(last = 3)
        fine.next(50, 20)
        repeat(60_000 / 20) { assertFalse(fine.next(0, 20)) }
    }

    @Test
    fun theQueueWaitsKeepsOrderAndDropsTheOldest() {
        val q = SampleQueue(6, 4)
        val out = ShortArray(2)
        q.add(shortArrayOf(1, 2), 2)
        assertFalse(q.take(out))
        q.add(shortArrayOf(3, 4, 5, 6, 7, 8), 6)
        assertTrue(q.take(out))
        assertArrayEquals(shortArrayOf(3, 4), out)
        assertTrue(q.take(out))
        assertTrue(q.take(out))
        assertFalse(q.take(out))
        assertArrayEquals(shortArrayOf(0, 0), out)
    }
}
