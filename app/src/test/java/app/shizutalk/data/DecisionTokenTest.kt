package app.shizutalk.data

import app.shizutalk.drive.MemoryPrefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionTokenTest {
    private val settings = Settings(MemoryPrefs())

    @Test
    fun aDecisionIsClaimedOnceByItsOwnToken() {
        val token = settings.startDecision()
        assertTrue(settings.decisionOpen(token))
        assertTrue(settings.claimDecision(token))
        assertFalse(settings.decisionPending)
        assertFalse(settings.claimDecision(token))
        assertFalse(settings.decisionOpen(token))
    }

    @Test
    fun anEndedCallCannotActForTheNextOne() {
        val first = settings.startDecision()
        settings.decisionPending = false
        val second = settings.startDecision()
        assertNotEquals(first, second)
        assertFalse(settings.decisionOpen(first))
        assertFalse(settings.claimDecision(first))
        assertTrue(settings.decisionPending)
        assertTrue(settings.claimDecision(second))
    }

    @Test
    fun aNumberThatArrivesClaimsWhateverIsPending() {
        val token = settings.startDecision()
        assertTrue(settings.claimDecision())
        assertFalse(settings.claimDecision(token))
        assertFalse(settings.claimDecision())
    }

    @Test
    fun nothingIsClaimedWhenNothingIsPending() {
        assertFalse(settings.claimDecision())
        assertFalse(settings.claimDecision(0L))
        assertFalse(settings.decisionOpen(0L))
    }
}
