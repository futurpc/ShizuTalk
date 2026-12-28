package app.shizutalk.drive

import app.shizutalk.data.DriveCopy
import app.shizutalk.data.JobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncRulesTest {
    private val all = SyncRules.Options()
    private val pinnedOnly = SyncRules.Options(pinnedOnly = true)
    private val free = SyncRules.Options(keepOnPhone = false)
    private val base = Samples.call("c1")
    private val now = base.endedAt + SyncRules.SETTLE_MS * 10
    private val uploaded = DriveCopy(audioId = "a", audioBytes = 100, audioFile = base.audioFile, metaId = "m", metaMd5 = "md5", audioMd5 = "am")

    @Test
    fun onlyFinishedCallsOutsideTheBinAreBackedUp() {
        assertTrue(SyncRules.eligible(base, all))
        assertFalse(SyncRules.eligible(base.copy(endedAt = 0), all))
        assertFalse(SyncRules.eligible(base.copy(deletedAt = 5), all))
        assertFalse(SyncRules.eligible(base.copy(error = "failed", durationMs = 0), all))
    }

    @Test
    fun pinnedOnlyLeavesOtherCallsAlone() {
        assertFalse(SyncRules.eligible(base, pinnedOnly))
        assertTrue(SyncRules.eligible(base.copy(pinned = true), pinnedOnly))
        assertFalse(SyncRules.needsAudio(base, null, 100, pinnedOnly))
        assertFalse(SyncRules.needsMeta(base, null, "x", pinnedOnly))
    }

    @Test
    fun aCallChosenForBackupIsBackedUpEvenWithPinnedOnly() {
        val chosen = SyncRules.requested(base)
        assertTrue(chosen.drive!!.requested)
        assertTrue(SyncRules.eligible(chosen, pinnedOnly))
        assertTrue(SyncRules.needsAudio(chosen, chosen.drive, 100, pinnedOnly))
        assertTrue(SyncRules.pending(chosen, 100, pinnedOnly))
        assertTrue(SyncRules.holdsForBackup(chosen, pinnedOnly))
        assertEquals(uploaded.copy(requested = true), SyncRules.requested(base.copy(drive = uploaded)).drive)
    }

    @Test
    fun onlyCallsThatCanBeBackedUpAreMarked() {
        val recording = base.copy(endedAt = 0)
        val trashed = base.copy(deletedAt = 5)
        val failed = base.copy(error = "failed", durationMs = 0)
        listOf(recording, trashed, failed).forEach { assertEquals(it, SyncRules.requested(it)) }
        assertFalse(SyncRules.eligible(trashed.copy(drive = DriveCopy(requested = true)), pinnedOnly))
    }

    @Test
    fun theMarkStaysUntilBothFilesAreVerifiedInDrive() {
        val chosen = base.copy(drive = uploaded.copy(requested = true))
        assertTrue(SyncRules.backedUp(chosen, 100, "md5"))
        assertFalse(SyncRules.fulfilled(chosen, 100, "md5").drive!!.requested)
        assertTrue(SyncRules.fulfilled(chosen, 100, "changed").drive!!.requested)
        assertTrue(SyncRules.fulfilled(chosen, 100, null).drive!!.requested)
        assertTrue(SyncRules.fulfilled(chosen, 90, "md5").drive!!.requested)
        assertTrue(SyncRules.fulfilled(chosen.copy(drive = chosen.drive!!.copy(audioMd5 = null)), 100, "md5").drive!!.requested)
        assertTrue(SyncRules.fulfilled(chosen.copy(drive = chosen.drive!!.copy(metaId = null)), 100, "md5").drive!!.requested)
        val onlyInDrive = chosen.copy(audioDeleted = true)
        assertFalse(SyncRules.fulfilled(onlyInDrive, 0, "md5").drive!!.requested)
        assertFalse(SyncRules.eligible(SyncRules.fulfilled(chosen, 100, "md5"), pinnedOnly))
    }

    @Test
    fun newRecordingIsUploaded() {
        assertTrue(SyncRules.needsAudio(base, null, 100, all))
        assertFalse(SyncRules.needsAudio(base, null, 0, all))
    }

    @Test
    fun uploadedRecordingIsNotUploadedAgain() {
        assertFalse(SyncRules.needsAudio(base, uploaded, 100, all))
    }

    @Test
    fun trimmedOrConvertedRecordingIsUploadedAgain() {
        assertTrue(SyncRules.needsAudio(base, uploaded, 90, all))
        assertTrue(SyncRules.needsAudio(base.copy(audioFile = "c1.m4a"), uploaded, 100, all))
    }

    @Test
    fun sidecarWaitsForTranscriptionAndSummary() {
        assertFalse(SyncRules.needsMeta(base.copy(transcript = JobState.RUNNING), null, "x", all))
        assertFalse(SyncRules.needsMeta(base.copy(transcript = JobState.QUEUED), null, "x", all))
        assertFalse(SyncRules.needsMeta(base.copy(summaryState = JobState.RUNNING), null, "x", all))
        assertTrue(SyncRules.needsMeta(base.copy(summaryState = JobState.QUEUED), null, "x", all))
    }

    @Test
    fun sidecarIsUploadedAgainWhenItChanges() {
        assertFalse(SyncRules.needsMeta(base, uploaded, "md5", all))
        assertTrue(SyncRules.needsMeta(base, uploaded, "other", all))
    }

    @Test
    fun keepingACopyNeverRemovesTheRecording() {
        assertFalse(SyncRules.mayRemove(base, uploaded, 100, "md5", all, now))
    }

    @Test
    fun freeUpSpaceRemovesOnlyWhatIsSafelyInDrive() {
        assertTrue(SyncRules.mayRemove(base, uploaded, 100, "md5", free, now))
        assertFalse(SyncRules.mayRemove(base, uploaded.copy(audioId = null), 100, "md5", free, now))
        assertFalse(SyncRules.mayRemove(base, uploaded, 90, "md5", free, now))
        assertFalse(SyncRules.mayRemove(base, uploaded, 100, "changed", free, now))
        assertFalse(SyncRules.mayRemove(base, uploaded.copy(metaId = null), 100, "md5", free, now))
        assertFalse(SyncRules.mayRemove(base, uploaded.copy(keepLocal = true), 100, "md5", free, now))
        assertFalse(SyncRules.mayRemove(base.copy(deletedAt = 1), uploaded, 100, "md5", free, now))
    }

    @Test
    fun freeUpSpaceWaitsUntilTheTranscriptIsDone() {
        assertFalse(SyncRules.mayRemove(base.copy(transcript = JobState.RUNNING), uploaded, 100, "md5", free, now))
        assertFalse(SyncRules.mayRemove(base.copy(transcript = JobState.NONE), uploaded, 100, "md5", free, base.endedAt + 60_000))
        assertTrue(SyncRules.mayRemove(base.copy(transcript = JobState.NONE), uploaded, 100, "md5", free, now))
        assertTrue(SyncRules.waitsToRemove(base.copy(transcript = JobState.NONE), 100, free, base.endedAt + 60_000))
        assertFalse(SyncRules.waitsToRemove(base, 100, free, now))
    }

    @Test
    fun autoDeleteWaitsForTheBackup() {
        assertTrue(SyncRules.holdsForBackup(base, all))
        assertTrue(SyncRules.holdsForBackup(base.copy(drive = uploaded.copy(metaId = null)), all))
        assertTrue(SyncRules.holdsForBackup(base.copy(drive = uploaded.copy(audioFile = "c1.mp3")), all))
        assertFalse(SyncRules.holdsForBackup(base.copy(drive = uploaded), all))
        assertFalse(SyncRules.holdsForBackup(base, pinnedOnly))
        assertFalse(SyncRules.holdsForBackup(base.copy(audioDeleted = true, drive = DriveCopy(metaId = "m")), all))
    }

    @Test
    fun pendingCountsCallsNotYetInDrive() {
        assertTrue(SyncRules.pending(base, 100, all))
        assertFalse(SyncRules.pending(base.copy(drive = uploaded), 100, all))
        assertTrue(SyncRules.pending(base.copy(drive = uploaded), 120, all))
        assertFalse(SyncRules.pending(base.copy(audioDeleted = true, drive = uploaded), 0, all))
    }

    @Test
    fun reconcileDropsAStaleRefWhenTheRecordingIsStillHere() {
        val call = base.copy(drive = uploaded)
        val copy = SyncRules.reconcile(call, 100, emptyList(), listOf(RemoteFile("m", md5 = "md5"))) { null }!!
        assertNull(copy.audioId)
        assertEquals("m", copy.metaId)
    }

    @Test
    fun reconcileKeepsTheRefOfACallThatIsOnlyInDrive() {
        val call = base.copy(audioDeleted = true, drive = uploaded)
        assertEquals("a", SyncRules.reconcile(call, 0, emptyList(), emptyList()) { null }!!.audioId)
    }

    @Test
    fun reconcileAdoptsAnUploadOnlyWhenItsContentMatches() {
        val remote = listOf(RemoteFile("x", size = 50, md5 = "other"), RemoteFile("y", size = 100, md5 = "mine"))
        val copy = SyncRules.reconcile(base, 100, remote, emptyList()) { "mine" }!!
        assertEquals("y", copy.audioId)
        assertEquals("mine", copy.audioMd5)
        assertEquals(base.audioFile, copy.audioFile)
        assertFalse(SyncRules.needsAudio(base, copy, 100, all))
    }

    @Test
    fun reconcileNeverAdoptsARemoteFileOfTheSameSizeWithOtherContent() {
        val remote = listOf(RemoteFile("bad", size = 100, md5 = "bad"))
        assertNull(SyncRules.reconcile(base, 100, remote, emptyList()) { "mine" })
        assertNull(SyncRules.reconcile(base, 100, listOf(RemoteFile("x", size = 100)), emptyList()) { "mine" })
        assertNull(SyncRules.reconcile(base, 100, listOf(RemoteFile("x", size = 50, md5 = "mine")), emptyList()) { "mine" })
    }

    @Test
    fun reconcileReadsTheLocalFileOnlyWhenSomethingCouldBeAdopted() {
        var reads = 0
        SyncRules.reconcile(base, 100, listOf(RemoteFile("x", size = 50, md5 = "a")), emptyList()) { reads++; "mine" }
        SyncRules.reconcile(base.copy(drive = uploaded.copy(audioMd5 = "m")), 100, listOf(RemoteFile("a", size = 100, md5 = "m")), emptyList()) { reads++; "mine" }
        assertEquals(0, reads)
    }

    @Test
    fun reconcileMarksAChangedRemoteCopyForUploadAgain() {
        val call = base.copy(drive = uploaded.copy(audioMd5 = "m"))
        val copy = SyncRules.reconcile(call, 100, listOf(RemoteFile("a", size = 100, md5 = "edited")), emptyList()) { "m" }!!
        assertEquals("a", copy.audioId)
        assertTrue(SyncRules.needsAudio(call, copy, 100, all))
        assertNull(copy.audioMd5)
    }

    @Test
    fun reconcileFillsTheAudioMd5FromDrive() {
        val copy = SyncRules.reconcile(base.copy(drive = uploaded.copy(audioMd5 = null)), 100, listOf(RemoteFile("a", size = 100, md5 = "m")), emptyList()) { null }!!
        assertEquals("m", copy.audioMd5)
    }

    @Test
    fun freeUpSpaceNeedsAKnownAudioMd5() {
        assertFalse(SyncRules.mayRemove(base, uploaded.copy(audioMd5 = null), 100, "md5", free, now))
    }

    @Test
    fun repeatedFailuresBackOffAndThenWaitForAChange() {
        var copy: app.shizutalk.data.DriveCopy? = null
        val sig = "c1.ogg:100:x"
        val delays = mutableListOf<Long>()
        repeat(SyncRules.MAX_FAILURES) { i ->
            copy = SyncRules.failed(copy, sig, 1000L * i)
            delays += (SyncRules.retryAt(copy, sig, manual = false) ?: 0L) - copy!!.failedAt
        }
        assertTrue(delays[0] > 0 && delays[1] > delays[0] && delays[2] > delays[1])
        assertEquals(Long.MAX_VALUE, SyncRules.retryAt(copy, sig, manual = false))
        assertTrue(SyncRules.stuck(copy))
        assertNull(SyncRules.retryAt(copy, sig, manual = true))
        assertNull(SyncRules.retryAt(copy, "c1.ogg:90:x", manual = false))
        assertEquals(1, SyncRules.failed(copy, "c1.ogg:90:x", 5).failures)
        assertFalse(SyncRules.pending(base.copy(drive = copy), 100, all))
        assertEquals(0, SyncRules.cleared(copy!!).failures)
    }

    @Test
    fun reconcileTracksTheSidecarInDrive() {
        val call = base.copy(drive = uploaded)
        assertEquals("new", SyncRules.reconcile(call, 100, listOf(RemoteFile("a", size = 100)), listOf(RemoteFile("m", md5 = "new"))) { null }!!.metaMd5)
        val gone = SyncRules.reconcile(call, 100, listOf(RemoteFile("a", size = 100)), emptyList()) { null }!!
        assertNull(gone.metaId)
        assertNull(gone.metaMd5)
    }

    @Test
    fun reconcileOfANewCallWithNothingInDriveStaysEmpty() {
        assertNull(SyncRules.reconcile(base, 100, emptyList(), emptyList()) { null })
    }

    @Test
    fun restoreSkipsCallsOnThePhoneAndAudioWithoutASidecar() {
        val remote = listOf(
            RemoteFile("a1", size = 10, props = DriveNames.audioProps("c1")),
            RemoteFile("m1", size = 2, props = DriveNames.metaProps("c1")),
            RemoteFile("a2", size = 10, props = DriveNames.audioProps("c2")),
            RemoteFile("m3", size = 2, props = DriveNames.metaProps("c3")),
            RemoteFile("a4", size = 10, props = DriveNames.audioProps("c4")),
            RemoteFile("m4", size = 2, props = DriveNames.metaProps("c4")),
            RemoteFile("x", size = 2),
        )
        val items = SyncRules.restorable(remote, setOf("c1"))
        assertEquals(listOf("c4", "c3"), items.map { it.meta.callId })
        assertEquals(listOf("a4"), items[0].audio.map { it.id })
        assertTrue(items[1].audio.isEmpty())
    }

    @Test
    fun restoreOffersCallsInTheBinButNotCallsInTheList() {
        val remote = listOf(
            RemoteFile("a1", size = 10, props = DriveNames.audioProps("c1")),
            RemoteFile("m1", size = 2, props = DriveNames.metaProps("c1")),
            RemoteFile("a2", size = 10, props = DriveNames.audioProps("c2")),
            RemoteFile("m2", size = 2, props = DriveNames.metaProps("c2")),
            RemoteFile("m3", size = 2, props = DriveNames.metaProps("c3")),
        )
        val items = SyncRules.restorable(remote, activeIds = setOf("c1"), binIds = setOf("c2"))
        assertEquals(listOf("c3", "c2"), items.map { it.meta.callId })
        assertEquals(listOf(false, true), items.map { it.inBin })
        assertEquals(listOf("a2"), items[1].audio.map { it.id })
    }

    @Test
    fun outOfBinKeepsARecordingThatIsStillOnThePhone() {
        val call = base.copy(deletedAt = 5, drive = uploaded)
        val item = SyncRules.Restorable(RemoteFile("m"), listOf(RemoteFile("other", size = 50, md5 = "x")), inBin = true)
        assertEquals(base.copy(drive = uploaded), SyncRules.outOfBin(call, item, "x", localSize = 100))
    }

    @Test
    fun outOfBinPlaysFromDriveWhenThePhoneCopyIsGone() {
        val item = SyncRules.Restorable(RemoteFile("m"), listOf(RemoteFile("big", size = 120, md5 = "b"), RemoteFile("a", size = 100, md5 = "am")), inBin = true)
        val onlyInDrive = base.copy(deletedAt = 5, audioDeleted = true, drive = uploaded)
        val back = SyncRules.outOfBin(onlyInDrive, item, "b", localSize = 0)
        assertNull(back.deletedAt)
        assertEquals("a", back.drive!!.audioId)
        assertTrue(back.onlyInDrive)

        val missing = base.copy(deletedAt = 5, audioUri = "content://gone", audioMissing = true, drive = DriveCopy(metaId = "m"))
        val linked = SyncRules.outOfBin(missing, item, "b", localSize = 0)
        assertNull(linked.deletedAt)
        assertTrue(linked.onlyInDrive)
        assertNull(linked.audioUri)
        assertFalse(linked.audioMissing)
        assertEquals(DriveCopy(audioId = "big", audioBytes = 120, audioFile = base.audioFile, metaId = "m", audioMd5 = "b"), linked.drive)
    }

    @Test
    fun outOfBinWithoutARecordingInDriveOnlyLeavesTheBin() {
        val call = base.copy(deletedAt = 5, audioMissing = true)
        val item = SyncRules.Restorable(RemoteFile("m"), emptyList(), inBin = true)
        assertEquals(base.copy(audioMissing = true), SyncRules.outOfBin(call, item, null, localSize = 0))
    }

    @Test
    fun restorePicksTheRecordingTheSidecarNames() {
        val good = RemoteFile("good", size = 10, md5 = "g")
        val bad = RemoteFile("bad", size = 12, md5 = "b")
        assertEquals("good", SyncRules.restoredAudio(listOf(bad, good), "g")?.id)
        assertNull(SyncRules.restoredAudio(listOf(bad), "g"))
        assertEquals("bad", SyncRules.restoredAudio(listOf(good, bad), null)?.id)
    }

    private fun text(id: String, callId: String = "c1", of: String? = "md5") =
        RemoteFile(id, props = DriveNames.textProps(callId, of ?: "").filterKeys { of != null || it != DriveNames.PROP_OF })

    @Test
    fun aCallWithTextGetsATextFileAndKeepsItInStepWithTheSidecar() {
        assertTrue(SyncRules.needsText(base, uploaded, "md5", wanted = true, all))
        assertFalse(SyncRules.needsText(base, uploaded.copy(textId = "t", textOf = "md5"), "md5", wanted = true, all))
        assertTrue(SyncRules.needsText(base, uploaded.copy(textId = "t", textOf = "md5"), "changed", wanted = true, all))
        assertTrue(SyncRules.needsText(base, uploaded.copy(textId = "t", textOf = null), "md5", wanted = true, all))
    }

    @Test
    fun aCallWithoutTextGetsNoFileButAnExistingOneIsStillRewritten() {
        assertFalse(SyncRules.needsText(base, uploaded, "md5", wanted = false, all))
        assertFalse(SyncRules.needsText(base, null, "md5", wanted = false, all))
        assertTrue(SyncRules.needsText(base, uploaded.copy(textId = "t", textOf = "old"), "md5", wanted = false, all))
        assertFalse(SyncRules.needsText(base, uploaded.copy(textId = "t", textOf = "md5"), "md5", wanted = false, all))
    }

    @Test
    fun theTextFileWaitsAndSkipsLikeTheSidecar() {
        assertFalse(SyncRules.needsText(base.copy(transcript = JobState.RUNNING), uploaded, "md5", wanted = true, all))
        assertFalse(SyncRules.needsText(base.copy(summaryState = JobState.RUNNING), uploaded, "md5", wanted = true, all))
        assertFalse(SyncRules.needsText(base, uploaded, "md5", wanted = true, pinnedOnly))
        assertFalse(SyncRules.needsText(base.copy(deletedAt = 5), uploaded, "md5", wanted = true, all))
        assertTrue(SyncRules.needsText(SyncRules.requested(base), uploaded, "md5", wanted = true, pinnedOnly))
    }

    @Test
    fun theTextFileDoesNotCountAsWaitingOrHoldTheCall() {
        val backedUp = base.copy(drive = uploaded.copy(audioBytes = 100))
        assertFalse(SyncRules.pending(backedUp, 100, all))
        assertFalse(SyncRules.holdsForBackup(backedUp, all))
        assertTrue(SyncRules.backedUp(backedUp, 100, "md5"))
    }

    @Test
    fun reconcileAdoptsATextFileFoundInDriveWithWhatItWasWrittenFor() {
        val copy = SyncRules.reconcile(base.copy(drive = uploaded), 100, listOf(RemoteFile("a", size = 100, md5 = "am")), emptyList(), listOf(text("t", of = "md5"))) { null }!!
        assertEquals("t", copy.textId)
        assertEquals("md5", copy.textOf)
        assertFalse(SyncRules.needsText(base, copy, "md5", wanted = true, all))
    }

    @Test
    fun reconcileKeepsTheKnownTextFileAndTakesItsMarkFromDrive() {
        val call = base.copy(drive = uploaded.copy(textId = "t2", textOf = "local"))
        val copy = SyncRules.reconcile(call, 100, listOf(RemoteFile("a", size = 100, md5 = "am")), emptyList(), listOf(text("t1", of = "x"), text("t2", of = "md5"))) { null }!!
        assertEquals("t2", copy.textId)
        assertEquals("md5", copy.textOf)
        val unmarked = SyncRules.reconcile(call, 100, listOf(RemoteFile("a", size = 100, md5 = "am")), emptyList(), listOf(text("t2", of = null))) { null }!!
        assertEquals("t2", unmarked.textId)
        assertNull(unmarked.textOf)
    }

    @Test
    fun reconcileForgetsATextFileThatIsGoneFromDrive() {
        val call = base.copy(drive = uploaded.copy(textId = "t", textOf = "md5"))
        val copy = SyncRules.reconcile(call, 100, listOf(RemoteFile("a", size = 100, md5 = "am")), listOf(RemoteFile("m", md5 = "md5")), emptyList()) { null }!!
        assertNull(copy.textId)
        assertNull(copy.textOf)
        assertTrue(SyncRules.needsText(base, copy, "md5", wanted = true, all))
    }

    @Test
    fun restoreNeverTakesATextFileForACallOrARecording() {
        val remote = listOf(
            RemoteFile("m1", size = 5, props = DriveNames.metaProps("c1")),
            RemoteFile("a1", size = 9, props = DriveNames.audioProps("c1")),
            text("t1", "c1"),
            text("t2", "c2"),
            RemoteFile("a3", size = 9, props = DriveNames.audioProps("c3")),
        )
        val items = SyncRules.restorable(remote, emptySet())
        assertEquals(listOf("m1"), items.map { it.meta.id })
        assertEquals(listOf("a1"), items.single().audio.map { it.id })
        assertTrue(SyncRules.restorable(remote, setOf("c1")).isEmpty())
    }
}
