package app.shizutalk.calls

import app.shizutalk.data.Direction
import org.junit.Assert.assertEquals
import org.junit.Test

class RingTrimTest {
    @Test fun cutsTheRingingOfAnOutgoingCall() {
        assertEquals(28_500L, RingTrim.leadMs(Direction.OUTGOING, audioMs = 70_000, talkSec = 40))
    }

    @Test fun leavesShortRingsAlone() {
        assertEquals(0L, RingTrim.leadMs(Direction.OUTGOING, audioMs = 41_500, talkSec = 40))
        assertEquals(0L, RingTrim.leadMs(Direction.OUTGOING, audioMs = 44_000, talkSec = 40))
    }

    @Test fun neverTouchesIncomingOrUnansweredCalls() {
        assertEquals(0L, RingTrim.leadMs(Direction.INCOMING, audioMs = 70_000, talkSec = 40))
        assertEquals(0L, RingTrim.leadMs(Direction.OUTGOING, audioMs = 30_000, talkSec = 0))
        assertEquals(0L, RingTrim.leadMs(Direction.UNKNOWN, audioMs = 70_000, talkSec = 40))
    }

    @Test fun neverCutsTheWholeFile() {
        assertEquals(0L, RingTrim.leadMs(Direction.OUTGOING, audioMs = 5_000, talkSec = 1))
    }

    @Test fun shiftsTheFallbackPoint() {
        assertEquals(-1L, RingTrim.shift(-1, 20_000))
        assertEquals(0L, RingTrim.shift(8_000, 20_000))
        assertEquals(10_000L, RingTrim.shift(30_000, 20_000))
    }
}
