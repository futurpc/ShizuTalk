package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import app.shizutalk.data.DriveCopy
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.TranscriptEdits
import app.shizutalk.data.Transcript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptEditingTest {

    @Test fun tipShowsOnceForAnEditableTranscript() {
        assertTrue(showEditTip(tipSeen = false, lines = 2, inProgress = false, editMode = false))
        assertFalse(showEditTip(tipSeen = true, lines = 2, inProgress = false, editMode = false))
    }

    @Test fun tipHidesWhileEditingOrWhenNothingToEdit() {
        assertFalse(showEditTip(tipSeen = false, lines = 2, inProgress = false, editMode = true))
        assertFalse(showEditTip(tipSeen = false, lines = 0, inProgress = false, editMode = false))
        assertFalse(showEditTip(tipSeen = false, lines = 2, inProgress = true, editMode = false))
    }

    private fun call(
        transcript: JobState = JobState.DONE,
        audioDeleted: Boolean = false,
        endedAt: Long = 2L,
        drive: DriveCopy? = null,
        audioMissing: Boolean = false,
    ) = CallRecord(
        id = "20261210-100000", startedAt = 1L, endedAt = endedAt, durationMs = 1L, audioFile = "a.ogg",
        transcript = transcript, audioDeleted = audioDeleted, drive = drive, audioMissing = audioMissing,
    )

    private val made = Transcript("he-zipformer", "he", listOf(Segment(0, 900, Speaker.ME, "a")), 0)
    private val inDrive = DriveCopy(audioId = "remote", audioBytes = 10)

    @Test fun editingNeedsATranscriptAndAFinishedCall() {
        assertTrue(canEditTranscript(call(), made))
        assertTrue(canEditTranscript(call(JobState.FAILED), made))
        assertFalse(canEditTranscript(call(), null))
        assertFalse(canEditTranscript(call(endedAt = 0L), made))
        assertFalse(canEditTranscript(call(JobState.QUEUED), made))
        assertFalse(canEditTranscript(call(JobState.RUNNING), made))
    }

    @Test fun aTranscriptWithNoLinesCanBeEditedSoALineCanBeAdded() {
        assertTrue(canEditTranscript(call(), made.copy(segments = emptyList())))
        assertTrue(canEditTranscript(call(), made.copy(segments = emptyList(), silent = true)))
        assertTrue(canEditTranscript(call(audioDeleted = true), made.copy(segments = emptyList())))
        assertFalse(showEditTip(tipSeen = false, lines = 0, inProgress = false, editMode = false))
    }

    @Test fun transcribeAgainNeedsATranscriptTheAudioAModelAndAFinishedCall() {
        assertTrue(canTranscribeAgain(call(), made, packInstalled = true, driveConnected = false))
        assertFalse(canTranscribeAgain(call(), null, packInstalled = true, driveConnected = true))
        assertFalse(canTranscribeAgain(call(), made, packInstalled = false, driveConnected = true))
        assertFalse(canTranscribeAgain(call(audioDeleted = true), made, packInstalled = true, driveConnected = true))
        assertFalse(canTranscribeAgain(call(endedAt = 0L), made, packInstalled = true, driveConnected = true))
    }

    @Test fun transcribeAgainOffersAnEmptyTranscriptToo() {
        assertTrue(canTranscribeAgain(call(), made.copy(segments = emptyList()), packInstalled = true, driveConnected = false))
    }

    @Test fun aCallKeptOnlyInDriveCanBeTranscribedWhileDriveIsConnected() {
        val cloud = call(audioDeleted = true, drive = inDrive)
        assertTrue(audioReachable(cloud, driveConnected = true))
        assertTrue(canTranscribeAgain(cloud, made, packInstalled = true, driveConnected = true))
        assertFalse(audioReachable(cloud, driveConnected = false))
        assertFalse(canTranscribeAgain(cloud, made, packInstalled = true, driveConnected = false))
    }

    @Test fun audioThatIsReallyGoneCannotBeTranscribed() {
        assertFalse(audioReachable(call(audioDeleted = true), driveConnected = true))
        assertFalse(audioReachable(call(audioDeleted = true, drive = DriveCopy(metaId = "meta")), driveConnected = true))
        assertFalse(audioReachable(call(audioDeleted = true, audioMissing = true, drive = inDrive), driveConnected = true))
        assertTrue(audioReachable(call(drive = inDrive), driveConnected = false))
    }

    @Test fun transcribeAgainAsksFirstOnlyWhenTheTranscriptHasEdits() {
        assertFalse(transcribeAgainAsks(made))
        assertTrue(transcribeAgainAsks(TranscriptEdits.replace(made, 0, "b", Speaker.ME, 5L)))
        assertTrue(transcribeAgainAsks(TranscriptEdits.delete(made, 0, 5L)))
    }

    @Test fun linesHideWhileATranscriptIsBeingMade() {
        assertEquals(1, shownLines(call(), made))
        assertEquals(0, shownLines(call(JobState.QUEUED), made))
        assertEquals(0, shownLines(call(JobState.RUNNING), made))
        assertEquals(1, shownLines(call(JobState.FAILED), made))
        assertEquals(0, shownLines(call(), null))
    }

    private fun line(start: Long, text: String) = Segment(start, start + 900, Speaker.ME, text)

    @Test fun lineKeysAreUniqueAndSurviveEdits() {
        val t = Transcript("pack", "en", listOf(line(0, "a"), line(1_000, "b"), line(2_000, "c")), createdAt = 0)
        val before = segmentKeys(t.segments)
        assertEquals(before.size, before.toSet().size)
        val edited = TranscriptEdits.replace(t, 1, "changed", Speaker.THEM, now = 1)
        assertEquals(before, segmentKeys(edited.segments))
        val deleted = TranscriptEdits.delete(t, 1, now = 1)
        assertEquals(listOf(before[0], before[2]), segmentKeys(deleted.segments))
        val added = TranscriptEdits.insertAfter(t, 0, "new", Speaker.THEM, now = 1)
        val keys = segmentKeys(added.segments)
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(listOf(before[0], before[1], before[2]), keys - keys[1])
    }

    @Test fun lineKeysStayUniqueWhenTwoLinesStartTogether() {
        val keys = segmentKeys(listOf(line(5, "a"), line(5, "b"), line(5, "c")))
        assertEquals(3, keys.toSet().size)
    }

    @Test fun severalCallsCanBeTranscribedWhenTheAudioAndAModelAreThere() {
        assertTrue(canTranscribeMany(call(), packInstalled = true, driveConnected = false))
        assertTrue(canTranscribeMany(call(JobState.NONE), packInstalled = true, driveConnected = false))
        assertTrue(canTranscribeMany(call(JobState.FAILED), packInstalled = true, driveConnected = false))
        assertFalse(canTranscribeMany(call(), packInstalled = false, driveConnected = true))
        assertFalse(canTranscribeMany(call(audioDeleted = true), packInstalled = true, driveConnected = true))
        assertFalse(canTranscribeMany(call(endedAt = 0L), packInstalled = true, driveConnected = true))
        assertFalse(canTranscribeMany(call(JobState.QUEUED), packInstalled = true, driveConnected = true))
        assertFalse(canTranscribeMany(call(JobState.RUNNING), packInstalled = true, driveConnected = true))
        assertTrue(canTranscribeMany(call(audioDeleted = true, drive = inDrive), packInstalled = true, driveConnected = true))
        assertFalse(canTranscribeMany(call(audioDeleted = true, drive = inDrive), packInstalled = true, driveConnected = false))
        assertTrue(canTranscribeMany(call().copy(durationMs = 0L), packInstalled = true, driveConnected = false))
    }

    @Test fun editedTranscriptsAreKeptApartSoTheyAreNeverReplacedWithoutAsking() {
        val plan = transcribePlan(listOf("a", "b", "c", "d")) { it == "b" || it == "d" }
        assertEquals(listOf("a", "c"), plan.plain)
        assertEquals(listOf("b", "d"), plan.edited)
        assertEquals(TranscribePlan(listOf("a"), emptyList()), transcribePlan(listOf("a")) { false })
    }
}
