package app.shizutalk.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SummaryActionTest {
    private fun action(summary: Boolean = false, transcript: Boolean = true, outdated: Boolean = false, noNano: Boolean = false, local: Boolean = false) =
        summaryAction(summary, transcript, outdated, noNano, local)

    @Test fun noTranscriptMeansNoButton() {
        assertEquals(SummaryAction.NONE, action(transcript = false))
        assertEquals(SummaryAction.NONE, action(summary = true, transcript = false))
    }

    @Test fun noWayToSummarizeMeansNoButton() {
        assertEquals(SummaryAction.NONE, action(noNano = true))
        assertEquals(SummaryAction.NONE, action(summary = true, noNano = true))
    }

    @Test fun firstSummaryUsesNanoWhenItMayBeThere() {
        assertEquals(SummaryAction.FIRST, action())
        assertEquals(SummaryAction.FIRST, action(local = true))
    }

    @Test fun firstSummaryOnThisPhoneWithoutNano() {
        assertEquals(SummaryAction.FIRST_LOCAL, action(noNano = true, local = true))
    }

    @Test fun existingSummaryOffersAgain() {
        assertEquals(SummaryAction.AGAIN, action(summary = true))
        assertEquals(SummaryAction.AGAIN, action(summary = true, noNano = true, local = true))
    }

    @Test fun editedTranscriptAsksForAnUpdate() {
        assertEquals(SummaryAction.UPDATE, action(summary = true, outdated = true))
        assertEquals(SummaryAction.UPDATE, action(summary = true, outdated = true, noNano = true, local = true))
    }

    @Test fun outdatedWithoutSummaryIsStillFirst() {
        assertEquals(SummaryAction.FIRST, action(outdated = true))
    }
}
