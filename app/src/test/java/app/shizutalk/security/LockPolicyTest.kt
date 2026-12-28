package app.shizutalk.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPolicyTest {
    @Test
    fun offNeverLocks() {
        assertFalse(LockPolicy.shouldLock(false, 0L, 1_000_000L, LockPolicy.IMMEDIATELY))
    }

    @Test
    fun noBackgroundTimeNeverLocks() {
        assertFalse(LockPolicy.shouldLock(true, null, 1_000_000L, LockPolicy.IMMEDIATELY))
    }

    @Test
    fun immediatelyLocksOnAnyReturn() {
        assertTrue(LockPolicy.shouldLock(true, 5_000L, 5_000L, LockPolicy.IMMEDIATELY))
    }

    @Test
    fun timeoutsWaitTheirTime() {
        assertFalse(LockPolicy.shouldLock(true, 0L, 59_999L, LockPolicy.ONE_MINUTE))
        assertTrue(LockPolicy.shouldLock(true, 0L, 60_000L, LockPolicy.ONE_MINUTE))
        assertFalse(LockPolicy.shouldLock(true, 0L, 299_999L, LockPolicy.FIVE_MINUTES))
        assertTrue(LockPolicy.shouldLock(true, 0L, 300_000L, LockPolicy.FIVE_MINUTES))
    }

    @Test
    fun returningFromSomethingTheAppOpenedDoesNotLockRightAway() {
        assertFalse(LockPolicy.shouldLock(true, 0L, 30_000L, LockPolicy.IMMEDIATELY, leftForApp = true))
        assertTrue(LockPolicy.shouldLock(true, 0L, LockPolicy.RETURN_GRACE, LockPolicy.IMMEDIATELY, leftForApp = true))
        assertTrue(LockPolicy.shouldLock(true, 0L, 300_000L, LockPolicy.FIVE_MINUTES, leftForApp = true))
        assertFalse(LockPolicy.shouldLock(true, 0L, 299_999L, LockPolicy.FIVE_MINUTES, leftForApp = true))
    }

    @Test
    fun onlyAStopRightAfterALaunchCountsAsLeavingForIt() {
        assertTrue(LockPolicy.leftForApp(10_000L, 10_400L))
        assertTrue(LockPolicy.leftForApp(10_000L, 10_000L + LockPolicy.LAUNCH_WINDOW))
        assertFalse(LockPolicy.leftForApp(10_000L, 10_001L + LockPolicy.LAUNCH_WINDOW))
        assertFalse(LockPolicy.leftForApp(null, 10_000L))
        assertFalse(LockPolicy.leftForApp(10_000L, 9_000L))
    }
}
