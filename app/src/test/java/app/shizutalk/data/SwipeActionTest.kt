package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeActionTest {
    @Test fun storedNamesAreStable() {
        assertEquals("delete", SwipeAction.DELETE.key)
        assertEquals("pin", SwipeAction.PIN.key)
        assertEquals("share", SwipeAction.SHARE.key)
        assertEquals("backup", SwipeAction.BACKUP.key)
        assertEquals("off", SwipeAction.OFF.key)
    }

    @Test fun keysRoundTrip() {
        SwipeAction.entries.forEach { assertEquals(it, SwipeAction.of(it.key, SwipeAction.OFF)) }
    }

    @Test fun rightPinsAndLeftDeletesByDefault() {
        assertEquals(SwipeAction.PIN, SwipeAction.RIGHT)
        assertEquals(SwipeAction.DELETE, SwipeAction.LEFT)
    }

    @Test fun missingOrUnknownFallsBack() {
        assertEquals(SwipeAction.PIN, SwipeAction.of(null, SwipeAction.PIN))
        assertEquals(SwipeAction.DELETE, SwipeAction.of("archive", SwipeAction.DELETE))
        assertEquals(SwipeAction.OFF, SwipeAction.of("SHARE", SwipeAction.OFF))
        assertEquals(SwipeAction.PIN, SwipeAction.of("", SwipeAction.PIN))
    }

    @Test fun positiveOffsetIsTheRightSwipe() {
        assertEquals(SwipeAction.SHARE, Swipes.side(10f, SwipeAction.SHARE, SwipeAction.DELETE))
        assertEquals(SwipeAction.DELETE, Swipes.side(-10f, SwipeAction.SHARE, SwipeAction.DELETE))
        assertNull(Swipes.side(0f, SwipeAction.SHARE, SwipeAction.DELETE))
    }

    @Test fun offSideMapsToNothing() {
        assertNull(Swipes.side(10f, SwipeAction.OFF, SwipeAction.DELETE))
        assertNull(Swipes.side(-10f, SwipeAction.PIN, SwipeAction.OFF))
    }

    @Test fun armsFromFortyPercentEitherWay() {
        assertFalse(Swipes.armed(159f, 400f))
        assertTrue(Swipes.armed(160f, 400f))
        assertTrue(Swipes.armed(-161f, 400f))
        assertFalse(Swipes.armed(160f, 0f))
    }

    @Test fun aSlowReleaseCommitsOnlyPastTheThreshold() {
        assertFalse(Swipes.commits(159f, 400f, 0f, 1500f))
        assertTrue(Swipes.commits(160f, 400f, 0f, 1500f))
        assertTrue(Swipes.commits(-260f, 400f, 0f, 1500f))
        assertTrue(Swipes.commits(200f, 400f, -3000f, 1500f))
        assertFalse(Swipes.commits(0f, 400f, 3000f, 1500f))
        assertFalse(Swipes.commits(160f, 0f, 3000f, 1500f))
    }

    @Test fun aFlickCommitsFromAQuarterOfTheRow() {
        assertTrue(Swipes.commits(100f, 400f, 1500f, 1500f))
        assertTrue(Swipes.commits(-120f, 400f, -2000f, 1500f))
        assertFalse(Swipes.commits(99f, 400f, 3000f, 1500f))
        assertFalse(Swipes.commits(120f, 400f, 1499f, 1500f))
        assertFalse(Swipes.commits(120f, 400f, -3000f, 1500f))
        assertFalse(Swipes.commits(-120f, 400f, 3000f, 1500f))
    }

    @Test fun ticksGrowTowardsTheThreshold() {
        assertEquals(0, Swipes.step(0f, 400f))
        assertEquals(0, Swipes.step(26f, 400f))
        assertEquals(1, Swipes.step(27f, 400f))
        assertEquals(3, Swipes.step(-81f, 400f))
        assertEquals(Swipes.STEPS - 1, Swipes.step(159f, 400f))
        assertEquals(Swipes.STEPS, Swipes.step(160f, 400f))
        assertEquals(Swipes.STEPS, Swipes.step(400f, 400f))
        assertEquals(0, Swipes.step(160f, 0f))
    }

    @Test fun aReleaseActsOnlyForTheSideItWasDraggedTo() {
        assertEquals(SwipeAction.PIN, Swipes.released(160f, 400f, 0f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = false))
        assertEquals(SwipeAction.DELETE, Swipes.released(-160f, 400f, 0f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = false))
        assertEquals(SwipeAction.DELETE, Swipes.released(-100f, 400f, -1500f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = false))
        assertNull(Swipes.released(159f, 400f, 0f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = false))
        assertNull(Swipes.released(120f, 400f, -3000f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = false))
        assertNull(Swipes.released(300f, 400f, 0f, 1500f, SwipeAction.OFF, SwipeAction.DELETE, cancelled = false))
        assertNull(Swipes.released(0f, 400f, 3000f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = false))
    }

    @Test fun aCancelledGestureNeverActs() {
        assertNull(Swipes.released(-300f, 400f, 0f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = true))
        assertNull(Swipes.released(300f, 400f, 0f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = true))
        assertNull(Swipes.released(-120f, 400f, -3000f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = true))
        assertEquals(SwipeAction.DELETE, Swipes.released(-300f, 400f, 0f, 1500f, SwipeAction.PIN, SwipeAction.DELETE, cancelled = false))
    }

    @Test fun onlyDeleteFliesOut() {
        assertTrue(Swipes.flies(SwipeAction.DELETE))
        listOf(SwipeAction.PIN, SwipeAction.SHARE, SwipeAction.BACKUP, SwipeAction.OFF).forEach { assertFalse(Swipes.flies(it)) }
    }

    @Test fun whichActionsACallAllows() {
        assertTrue(Swipes.usable(SwipeAction.DELETE, inProgress = false, hasAudio = false, backupOn = false))
        assertTrue(Swipes.usable(SwipeAction.PIN, inProgress = false, hasAudio = true, backupOn = false))
        assertTrue(Swipes.usable(SwipeAction.SHARE, inProgress = false, hasAudio = true, backupOn = false))
        assertFalse(Swipes.usable(SwipeAction.SHARE, inProgress = false, hasAudio = false, backupOn = true))
        assertFalse(Swipes.usable(SwipeAction.OFF, inProgress = false, hasAudio = true, backupOn = true))
        SwipeAction.entries.forEach { assertFalse(Swipes.usable(it, inProgress = true, hasAudio = true, backupOn = true)) }
    }

    @Test fun backUpWorksOnlyWhileDriveBackupIsOn() {
        assertTrue(Swipes.usable(SwipeAction.BACKUP, inProgress = false, hasAudio = true, backupOn = true))
        assertTrue(Swipes.usable(SwipeAction.BACKUP, inProgress = false, hasAudio = false, backupOn = true))
        assertFalse(Swipes.usable(SwipeAction.BACKUP, inProgress = false, hasAudio = true, backupOn = false))
        assertEquals(SwipeAction.BACKUP, SwipeAction.of("backup", SwipeAction.PIN))
        assertEquals(listOf(SwipeAction.DELETE, SwipeAction.PIN, SwipeAction.BACKUP, SwipeAction.SHARE, SwipeAction.OFF), SwipeAction.entries)
    }
}
