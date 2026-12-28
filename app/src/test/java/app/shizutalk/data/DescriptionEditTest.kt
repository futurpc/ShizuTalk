package app.shizutalk.data

import app.shizutalk.ui.CallsView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DescriptionEditTest {
    private val generated = CallRecord(
        id = "20260101-090000",
        startedAt = 1_700_000_000_000,
        endedAt = 1_700_000_060_000,
        audioFile = "20260101-090000.ogg",
        summary = "They agreed to move the delivery to Thursday.",
        summaryState = JobState.DONE,
        headline = "Delivery moved to Thursday",
    )

    @Test fun savingTheGeneratedTextUnchangedKeepsTheCallAsItWas() {
        val saved = generated.withHeadline("Delivery moved to Thursday")
        assertSame(generated, saved)
        assertFalse(saved.headlineEdited)
        assertFalse(CallsView.hasOwnNote(saved))
    }

    @Test fun onlySpacesAddedIsStillUnchanged() {
        assertSame(generated, generated.withHeadline("  Delivery   moved to Thursday \n"))
    }

    @Test fun changedTextBecomesTheUsersOwnNote() {
        val saved = generated.withHeadline("Delivery moved to Friday")
        assertEquals("Delivery moved to Friday", saved.headline)
        assertTrue(saved.headlineEdited)
        assertTrue(CallsView.hasOwnNote(saved))
    }

    @Test fun anOwnNoteSavedAgainStaysOwn() {
        val own = generated.withHeadline("Ask about the invoice")
        assertSame(own, own.withHeadline("Ask about the invoice"))
        assertTrue(own.withHeadline("Ask about the invoice").headlineEdited)
    }

    @Test fun clearingTheBoxHandsTheDescriptionBackToTheApp() {
        val own = generated.withHeadline("Ask about the invoice")
        val cleared = own.withHeadline("   ")
        assertNull(cleared.headline)
        assertFalse(cleared.headlineEdited)
        assertTrue(cleared.needsHeadline)
    }

    @Test fun clearingWhenThereIsNothingChangesNothing() {
        val empty = generated.copy(headline = null)
        assertSame(empty, empty.withHeadline(""))
    }

    @Test fun firstTextOnACallWithoutADescriptionIsTheUsersOwn() {
        val saved = generated.copy(headline = null).withHeadline("Call back after lunch")
        assertEquals("Call back after lunch", saved.headline)
        assertTrue(saved.headlineEdited)
    }
}
