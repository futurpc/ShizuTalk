package app.shizutalk.server

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAlertTest {
    private val hour = 3600_000L
    private val now = 1000 * hour

    @Test
    fun aRevokedKeyIsReportedAtOnceAndThenOnceADay() {
        assertTrue(ServerAlert.due(ServerProblem.KEY, since = now, shownAt = 0, now = now))
        assertFalse(ServerAlert.due(ServerProblem.KEY, since = now - 2 * hour, shownAt = now - 2 * hour, now = now))
        assertTrue(ServerAlert.due(ServerProblem.KEY, since = now - 30 * hour, shownAt = now - 25 * hour, now = now))
    }

    @Test
    fun aShortLossOfTheNetworkIsNotReported() {
        assertFalse(ServerAlert.due(ServerProblem.NETWORK, since = now - 2 * hour, shownAt = 0, now = now))
        assertTrue(ServerAlert.due(ServerProblem.NETWORK, since = now - 25 * hour, shownAt = 0, now = now))
    }

    @Test
    fun aNewProblemIsReportedEvenIfAnOldOneWasShownToday() {
        assertTrue(ServerAlert.due(ServerProblem.KEY, since = now - hour, shownAt = now - 3 * hour, now = now))
    }
}
