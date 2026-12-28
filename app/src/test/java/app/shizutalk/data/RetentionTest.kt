package app.shizutalk.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetentionTest {
    private val day = 24 * 3600_000L
    private val now = 1_800_000_000_000L

    @Test fun neverDeletesWhenOff() {
        assertFalse(Retention.expired(now - 400 * day, 0, now))
    }

    @Test fun deletesOnlyOlderThanThePeriod() {
        assertTrue(Retention.expired(now - 31 * day, 30, now))
        assertFalse(Retention.expired(now - 29 * day, 30, now))
    }

    @Test fun skipsCallsThatHaveNotEnded() {
        assertFalse(Retention.expired(0, 7, now))
    }

    @Test fun keepsPinnedCalls() {
        assertFalse(Retention.shouldDelete(now - 400 * day, true, 30, now))
        assertTrue(Retention.shouldDelete(now - 400 * day, false, 30, now))
    }
}
