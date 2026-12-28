package app.shizutalk.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeSheetTest {
    @Test fun noTickWhileBothThumbsStayInTheSameShownSecond() {
        assertFalse(shownSecondChanged(1_100f..20_900f, 1_950f..20_050f))
    }

    @Test fun ticksWhenTheStartThumbReachesTheNextSecond() {
        assertTrue(shownSecondChanged(1_999f..21_000f, 2_000f..21_000f))
    }

    @Test fun ticksWhenTheEndThumbDropsToThePreviousSecond() {
        assertTrue(shownSecondChanged(0f..21_000f, 0f..20_999f))
    }

    @Test fun matchesTheSecondTheLabelShows() {
        val before = 4_999f..9_000f
        val after = 5_000f..9_000f
        assertTrue(formatDuration(before.start.toLong()) != formatDuration(after.start.toLong()))
        assertTrue(shownSecondChanged(before, after))
    }
}
