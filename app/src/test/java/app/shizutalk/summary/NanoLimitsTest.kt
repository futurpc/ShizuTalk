package app.shizutalk.summary

import com.google.mlkit.genai.common.GenAiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NanoLimitsTest {
    @Test fun busyQuotaAndBackgroundAreLimits() {
        assertTrue(NanoLimits.isLimit(9, null))
        assertTrue(NanoLimits.isLimit(27, null))
        assertTrue(NanoLimits.isLimit(30, null))
        assertTrue(NanoLimits.isLimit(0, "Either your app is out of usage quota (try again later)"))
        assertFalse(NanoLimits.isLimit(4, "Request processing error"))
        assertFalse(NanoLimits.isLimit(16, null))
        assertFalse(NanoLimits.isLimit(null, null))
    }

    @Test fun findsALimitInsideOtherExceptions() {
        val busy = GenAiException("[ErrorCode 9] Request cannot be processed.", null, 9)
        val found = NanoLimits.limitOf(RuntimeException("wrapped", busy))
        assertNotNull(found)
        assertEquals(9, found!!.code)
        assertFalse(found.background)
        assertTrue(NanoLimits.limitOf(GenAiException("blocked", null, 30))!!.background)
        assertNull(NanoLimits.limitOf(GenAiException("bad request", null, 4)))
        assertNull(NanoLimits.limitOf(IllegalStateException("quota")))
        assertEquals(found, NanoLimits.limitOf(found))
    }

    @Test fun backsOffInStepsAndCaps() {
        val b = NanoLimits.Backoff(longArrayOf(60_000, 300_000, 900_000))
        assertFalse(b.waiting(0))
        assertEquals(60_000, b.hit(1_000))
        assertTrue(b.waiting(60_000))
        assertFalse(b.waiting(61_000))
        assertEquals(300_000, b.hit(100_000))
        assertEquals(900_000, b.hit(500_000))
        assertEquals(900_000, b.hit(2_000_000))
        b.reset()
        assertEquals(0, b.strikes)
        assertEquals(60_000, b.hit(0))
    }

    @Test fun honoursALongerRetryHintUpToTheCap() {
        val b = NanoLimits.Backoff(longArrayOf(60_000, 300_000, 900_000))
        assertEquals(120_000, b.hit(0, 120_000))
        b.reset()
        assertEquals(900_000, b.hit(0, 3_600_000))
        b.reset()
        assertEquals(60_000, b.hit(0, 5_000))
    }

    @Test fun pacesRequestsAFewSecondsApart() {
        assertEquals(3_000, NanoLimits.nextDelay(lastEndMs = 10_000, now = 10_000))
        assertEquals(1_000, NanoLimits.nextDelay(lastEndMs = 10_000, now = 12_000))
        assertEquals(0, NanoLimits.nextDelay(lastEndMs = 10_000, now = 20_000))
        assertEquals(0, NanoLimits.nextDelay(lastEndMs = 0, now = 5_000_000))
    }
}
