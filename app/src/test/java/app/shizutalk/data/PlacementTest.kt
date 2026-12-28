package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacementTest {
    private val since = 1_000_000L
    private val now = 2_000_000L
    private fun call(
        startedAt: Long = since + 10,
        endedAt: Long = since + 60_000,
        audioUri: String? = null,
        transcript: JobState = JobState.DONE,
        deleted: Boolean = false,
        audioDeleted: Boolean = false,
        missing: Boolean = false,
    ) = CallRecord(
        id = "c", startedAt = startedAt, endedAt = endedAt, audioFile = "c.ogg", audioUri = audioUri,
        transcript = transcript, deletedAt = if (deleted) now else null, audioDeleted = audioDeleted, audioMissing = missing,
    )

    @Test
    fun newCallsSettleOnceTheTranscriptIsDone() {
        assertTrue(Placement.settleNow(call(), since))
        assertTrue(Placement.settleNow(call(transcript = JobState.FAILED), since))
        assertFalse(Placement.settleNow(call(transcript = JobState.RUNNING), since))
        assertFalse(Placement.settleNow(call(transcript = JobState.QUEUED), since))
    }

    @Test
    fun olderCallsStayUnlessMovedOnPurpose() {
        assertFalse(Placement.settleNow(call(startedAt = since - 1), since))
        assertTrue(Placement.movable(call(startedAt = since - 1)))
    }

    @Test
    fun inProgressBinnedAndMovedCallsAreLeftAlone() {
        assertFalse(Placement.settleNow(call(endedAt = 0), since))
        assertFalse(Placement.settleNow(call(deleted = true), since))
        assertFalse(Placement.settleNow(call(audioUri = "content://x"), since))
        assertFalse(Placement.settleNow(call(audioDeleted = true), since))
        assertFalse(Placement.movable(call(deleted = true)))
    }

    @Test
    fun sweepWaitsForAFreshCallToBeQueued() {
        val fresh = call(transcript = JobState.NONE, endedAt = now - 10_000)
        assertFalse(Placement.settleLater(fresh, since, now))
        assertTrue(Placement.settleLater(fresh.copy(endedAt = now - Placement.SETTLE_AFTER_MS - 1), since, now))
        assertTrue(Placement.settleLater(call(endedAt = now - 10_000), since, now))
    }

    @Test
    fun returnableOnlyWhenInTheFolder() {
        assertTrue(Placement.returnable(call(audioUri = "content://x")))
        assertFalse(Placement.returnable(call()))
        assertFalse(Placement.returnable(call(audioUri = "content://x", audioDeleted = true)))
    }

    @Test
    fun missingFilesAreMarkedAndRecovered() {
        val inFolder = call(audioUri = "content://x")
        val missing = Placement.check(inFolder, exists = false)!!
        assertTrue(missing.audioDeleted)
        assertTrue(missing.audioMissing)
        assertNull(Placement.check(inFolder, exists = true))
        val back = Placement.check(missing, exists = true)!!
        assertFalse(back.audioDeleted)
        assertFalse(back.audioMissing)
        assertNull(Placement.check(call(), exists = false))
        assertNull(Placement.check(call(audioUri = "content://x", audioDeleted = true), exists = false))
    }

    @Test
    fun autoDeletedFolderCallsAreNotRevived() {
        val deleted = call(audioUri = null, audioDeleted = true)
        assertNull(Placement.check(deleted, exists = true))
        assertEquals(false, Placement.isPrivate(deleted))
    }
}
