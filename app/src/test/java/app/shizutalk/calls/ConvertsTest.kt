package app.shizutalk.calls

import app.shizutalk.data.CallRecord
import app.shizutalk.data.DriveCopy
import app.shizutalk.shell.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvertsTest {
    private fun call(id: String, ext: String = "ogg", ended: Boolean = true, deleted: Boolean = false, inDrive: Boolean = false) = CallRecord(
        id = id,
        startedAt = 1L,
        endedAt = if (ended) 2L else 0L,
        audioFile = "$id.$ext",
        audioDeleted = deleted,
        drive = if (inDrive) DriveCopy(audioId = "remote-$id") else null,
    )

    @Test
    fun progressCountsTheCallInHand() {
        assertEquals(0.5f, Converts.Progress("mp3", 1, 2, 0, 0f, false).fraction, 0.001f)
        assertEquals(0.75f, Converts.Progress("mp3", 1, 2, 0, 0.5f, false).fraction, 0.001f)
        assertEquals(1f, Converts.Progress("mp3", 2, 2, 1, 0f, true).fraction, 0.001f)
        assertEquals(1f, Converts.Progress("mp3", 0, 0, 0, 0f, true).fraction, 0.001f)
    }

    @Test
    fun aRecordingOnlyInDriveIsNeverAlreadyInTheChosenFormat() {
        val drive = listOf(call("a", deleted = true, inDrive = true))
        for (format in AudioQuality.FORMATS) {
            val plan = Converts.plan(drive, format)
            assertEquals(0, plan.ready)
            assertEquals(0, plan.same)
            assertEquals(emptyList<String>(), plan.todo)
            assertEquals(1, plan.inDrive)
            assertEquals(0, plan.gone)
        }
    }

    @Test
    fun aDriveOnlyRecordingAsksToDownloadWhileDriveIsConnectedAndToConnectDriveOtherwise() {
        val mixed = Converts.plan(listOf(call("a"), call("b", deleted = true, inDrive = true)), AudioQuality.MP3)
        assertEquals(Converts.DriveNote.DOWNLOAD, mixed.driveNote(driveConnected = true))
        assertEquals(Converts.DriveNote.CONNECT, mixed.driveNote(driveConnected = false))
        val onPhone = Converts.plan(listOf(call("a"), call("gone", deleted = true)), AudioQuality.MP3)
        assertNull(onPhone.driveNote(driveConnected = true))
        assertNull(onPhone.driveNote(driveConnected = false))
    }

    @Test
    fun aRecordingWhoseAudioIsGoneIsCountedAsGone() {
        val plan = Converts.plan(listOf(call("a", deleted = true)), AudioQuality.MP3)
        assertEquals(0, plan.ready)
        assertEquals(0, plan.inDrive)
        assertEquals(1, plan.gone)
    }

    @Test
    fun onlyRecordingsOnThePhoneAreConvertedAndCounted() {
        val calls = listOf(
            call("opus"),
            call("aac", ext = "m4a"),
            call("mp3", ext = "mp3"),
            call("drive", deleted = true, inDrive = true),
            call("gone", deleted = true),
            call("live", ended = false),
        )
        val plan = Converts.plan(calls, AudioQuality.MP3)
        assertEquals(listOf("opus", "aac"), plan.todo)
        assertEquals(1, plan.same)
        assertEquals(3, plan.ready)
        assertEquals(1, plan.inDrive)
        assertEquals(1, plan.gone)
    }

    @Test
    fun alreadyInThisFormatOnlyWhenEveryConvertibleRecordingIs() {
        val plan = Converts.plan(listOf(call("a"), call("b", deleted = true, inDrive = true)), AudioQuality.OPUS)
        assertEquals(emptyList<String>(), plan.todo)
        assertEquals(1, plan.same)
        assertEquals(1, plan.inDrive)
    }

    @Test
    fun convertIsOfferedForRecordingsOnThePhoneOrOnesThatCanBeDownloaded() {
        assertTrue(Converts.offered(listOf(call("a")), canDownload = false))
        assertTrue(Converts.offered(listOf(call("a"), call("b", deleted = true)), canDownload = false))
        assertTrue(Converts.offered(listOf(call("b", deleted = true, inDrive = true)), canDownload = true))
        assertFalse(Converts.offered(listOf(call("b", deleted = true, inDrive = true)), canDownload = false))
        assertFalse(Converts.offered(listOf(call("b", deleted = true)), canDownload = true))
        assertFalse(Converts.offered(listOf(call("c", ended = false)), canDownload = true))
        assertFalse(Converts.offered(emptyList(), canDownload = true))
    }
}
