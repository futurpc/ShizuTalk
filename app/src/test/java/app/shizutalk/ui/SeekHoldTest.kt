package app.shizutalk.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekHoldTest {
    @Test fun holdsTheTargetWhileThePlayerStillReportsTheOldPosition() {
        assertFalse(SeekHold.settled(target = 30_000, actual = 4_000, elapsedMs = 100))
    }

    @Test fun releasesOnceThePlayerReachesTheTarget() {
        assertTrue(SeekHold.settled(target = 30_000, actual = 30_120, elapsedMs = 100))
    }

    @Test fun releasesWhenPlaybackHasMovedOnSlightly() {
        assertTrue(SeekHold.settled(target = 30_000, actual = 29_700, elapsedMs = 50))
    }

    @Test fun givesUpAfterAWhileSoTheThumbNeverSticks() {
        assertTrue(SeekHold.settled(target = 30_000, actual = 0, elapsedMs = 1_600))
    }
}
