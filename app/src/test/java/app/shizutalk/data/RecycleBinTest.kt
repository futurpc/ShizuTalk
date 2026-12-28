package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecycleBinTest {
    private val day = 24 * 3600_000L
    private val deleted = 1_800_000_000_000L

    @Test fun expiresAfterTheChosenDays() {
        assertFalse(RecycleBin.expired(deleted, 30, deleted + 29 * day))
        assertFalse(RecycleBin.expired(deleted, 30, deleted + 30 * day - 1))
        assertTrue(RecycleBin.expired(deleted, 30, deleted + 30 * day))
        assertTrue(RecycleBin.expired(deleted, 7, deleted + 40 * day))
    }

    @Test fun neverExpiresWhenSetToNever() {
        assertFalse(RecycleBin.expired(deleted, 0, deleted + 5000 * day))
        assertNull(RecycleBin.daysLeft(deleted, 0, deleted))
    }

    @Test fun daysLeftRoundsUp() {
        assertEquals(30, RecycleBin.daysLeft(deleted, 30, deleted))
        assertEquals(30, RecycleBin.daysLeft(deleted, 30, deleted + 1))
        assertEquals(29, RecycleBin.daysLeft(deleted, 30, deleted + day))
        assertEquals(1, RecycleBin.daysLeft(deleted, 30, deleted + 30 * day - 1))
        assertEquals(0, RecycleBin.daysLeft(deleted, 30, deleted + 31 * day))
    }

    @Test fun pinnedCallsAreNotSentToTheBin() {
        assertFalse(Retention.shouldDelete(deleted - 400 * day, true, 30, deleted))
    }
}
