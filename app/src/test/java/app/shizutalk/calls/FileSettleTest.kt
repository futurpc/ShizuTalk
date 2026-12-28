package app.shizutalk.calls

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSettleTest {
    private class Clock {
        var t = 0L
        val sizes = ArrayList<Long>()
    }

    private fun settle(growth: (Long) -> Long): Pair<Boolean, Clock> {
        val c = Clock()
        val ok = runBlocking {
            FileSettle.await(
                size = { growth(c.t).also { c.sizes += it } },
                now = { c.t },
                wait = { c.t += it },
            )
        }
        return ok to c
    }

    @Test
    fun aFinishedFileSettlesAfterTheQuietPeriod() {
        val (ok, c) = settle { 4_096L }
        assertTrue(ok)
        assertEquals(FileSettle.QUIET_MS, c.t)
    }

    @Test
    fun aFileStillBeingWrittenWaitsUntilItStops() {
        val (ok, c) = settle { t -> minOf(t, 3_000L) * 10 }
        assertTrue(ok)
        assertTrue(c.t >= 3_000L + FileSettle.QUIET_MS)
        assertEquals(30_000L, c.sizes.last())
    }

    @Test
    fun aFileThatNeverStopsGivesUpInTime() {
        val (ok, c) = settle { t -> t }
        assertFalse(ok)
        assertTrue(c.t <= FileSettle.MAX_MS + FileSettle.STEP_MS)
    }
}
