package app.shizutalk.drive

import app.shizutalk.data.Folder
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DriveBackupTest {
    @get:Rule val temp = TemporaryFolder()

    private val drive = FakeDrive()
    private val host by lazy { FakeHost(temp.newFolder("calls")) }
    private val keep = SyncRules.Options()
    private val free = SyncRules.Options(keepOnPhone = false)

    private fun backup(stopped: () -> Boolean = { false }) = DriveBackup(drive, host, stopped)

    private fun run(options: SyncRules.Options = keep): DriveBackup.Result {
        val b = backup()
        return b.run(b.folder(null)!!, options)
    }

    @Test
    fun createsTheFolderOnceAndFindsItLater() {
        val first = backup().folder(null)
        assertEquals(first, backup().folder(first))
        assertEquals(first, backup().folder(null))
        assertEquals(first, backup().folder("deleted"))
        drive.folder = drive.folder!!.copy(trashed = true)
        assertTrue(backup().folder(first) != first)
    }

    @Test
    fun restoreDoesNotCreateAFolder() {
        assertNull(backup().folder(null, create = false))
        assertNull(drive.folder)
    }

    @Test
    fun uploadsRecordingAndSidecarThenNothingMore() {
        host.put(Samples.call("c1"), ByteArray(100) { 1 }, Samples.transcript())
        val first = run()
        assertEquals(1, first.uploaded)
        assertEquals(1, drive.uploads)
        assertEquals(1, drive.puts(DriveNames.META))
        assertEquals(1, drive.puts(DriveNames.TEXT))
        val copy = host.calls["c1"]!!.drive!!
        assertEquals(100L, copy.audioBytes)
        assertEquals("c1.ogg", copy.audioFile)
        assertNotNull(copy.metaId)
        assertTrue(host.calls["c1"]!!.inDrive)
        assertFalse(host.calls["c1"]!!.onlyInDrive)

        val second = run()
        assertEquals(0, second.uploaded)
        assertEquals(1, drive.uploads)
        assertEquals(1, drive.puts(DriveNames.META))
        assertEquals(1, drive.puts(DriveNames.TEXT))
    }

    @Test
    fun sidecarHoldsTheTranscriptAndGoesNextToTheAudio() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        val meta = drive.ofKind(DriveNames.META).single()
        val audio = drive.ofKind(DriveNames.AUDIO).single()
        assertEquals("c1", meta.callId)
        assertEquals("c1", audio.callId)
        assertTrue(meta.name.endsWith(" Dana.json"))
        assertTrue(audio.name.endsWith(" Dana.ogg"))
        val sidecar = Sidecar.decode(drive.read(meta.id))!!
        assertEquals(Samples.transcript(), sidecar.transcript)
        assertEquals("Talked about the delivery.", sidecar.summary)
    }

    @Test
    fun aChangedTranscriptUploadsOnlyTheSidecarAgain() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        val metaId = host.calls["c1"]!!.drive!!.metaId
        host.transcripts["c1"] = Samples.transcript().copy(edited = true, editedAt = 9)
        run()
        assertEquals(1, drive.uploads)
        assertEquals(2, drive.puts(DriveNames.META))
        assertEquals(2, drive.puts(DriveNames.TEXT))
        assertEquals(1, drive.ofKind(DriveNames.TEXT).size)
        assertEquals(metaId, host.calls["c1"]!!.drive!!.metaId)
        assertEquals(1, drive.ofKind(DriveNames.META).size)
        assertTrue(Sidecar.decode(drive.read(metaId!!))!!.transcript!!.edited)
    }

    @Test
    fun aTrimmedRecordingReplacesTheSameFileInDrive() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10), Samples.transcript())
        run()
        val audioId = host.calls["c1"]!!.drive!!.audioId
        host.file(call).writeBytes(ByteArray(6) { 2 })
        run()
        assertEquals(2, drive.uploads)
        assertEquals(audioId, host.calls["c1"]!!.drive!!.audioId)
        assertArrayEquals(ByteArray(6) { 2 }, drive.read(audioId!!))
        assertEquals(1, drive.ofKind(DriveNames.AUDIO).size)
    }

    @Test
    fun theSidecarWaitsWhileTheCallIsTranscribed() {
        host.put(Samples.call("c1").copy(transcript = JobState.RUNNING, summary = null, summaryState = JobState.NONE), ByteArray(10))
        run()
        assertEquals(1, drive.uploads)
        assertEquals(0, drive.puts)
        host.update("c1") { it.copy(transcript = JobState.DONE) }
        host.transcripts["c1"] = Samples.transcript()
        run()
        assertEquals(1, drive.puts(DriveNames.META))
        assertEquals(1, drive.puts(DriveNames.TEXT))
    }

    @Test
    fun keepingACopyLeavesTheRecordingOnThePhone() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10), Samples.transcript())
        run(keep)
        assertTrue(host.file(call).isFile)
        assertFalse(host.calls["c1"]!!.audioDeleted)
    }

    @Test
    fun freeUpSpaceRemovesTheRecordingOnceItIsInDrive() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10), Samples.transcript())
        val result = run(free)
        assertEquals(1, result.removed)
        assertFalse(host.file(call).exists())
        val now = host.calls["c1"]!!
        assertTrue(now.onlyInDrive)
        assertEquals(JobState.DONE, now.transcript)
        assertNotNull(host.transcripts["c1"])
    }

    @Test
    fun freeUpSpaceKeepsACallTheUserDownloaded() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10), Samples.transcript())
        run(keep)
        host.update("c1") { it.copy(drive = it.drive!!.copy(keepLocal = true)) }
        run(free)
        assertTrue(host.file(call).isFile)
    }

    @Test
    fun freeUpSpaceNeverRemovesWhatFailedToUpload() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10), Samples.transcript())
        drive.failFor += "c1"
        val result = run(free)
        assertEquals(1, result.failed)
        assertTrue(host.file(call).isFile)
        assertFalse(host.calls["c1"]!!.audioDeleted)
    }

    @Test
    fun freeUpSpaceWaitsForAFreshCallToBeTranscribed() {
        val call = Samples.call("c1").copy(transcript = JobState.NONE)
        host.clock = call.endedAt + 60_000
        host.put(call, ByteArray(10))
        val result = run(free)
        assertTrue(result.deferred)
        assertTrue(host.file(call).isFile)
        host.clock = call.endedAt + SyncRules.SETTLE_MS + 1
        assertEquals(1, run(free).removed)
    }

    @Test
    fun oneFailedCallDoesNotStopTheOthers() {
        host.put(Samples.call("c1", startedAt = 1), ByteArray(10))
        host.put(Samples.call("c2", startedAt = 2), ByteArray(10))
        drive.failFor += "c2"
        val result = run()
        assertEquals(1, result.failed)
        assertEquals(1, result.uploaded)
        assertNotNull(result.error)
        assertTrue(host.calls["c1"]!!.inDrive)
        assertFalse(host.calls["c2"]!!.inDrive)
    }

    @Test
    fun anExpiredSignInStopsThePass() {
        host.put(Samples.call("c1"), ByteArray(10))
        val b = backup()
        val folder = b.folder(null)!!
        drive.authFails = true
        try {
            b.run(folder, keep)
            fail()
        } catch (e: DriveError) {
            assertEquals(DriveError.Kind.AUTH, e.kind)
        }
    }

    @Test
    fun aFullDriveStopsThePass() {
        host.put(Samples.call("c1", startedAt = 1), ByteArray(10))
        host.put(Samples.call("c2", startedAt = 2), ByteArray(10))
        drive.fullAfter = 1
        try {
            run()
            fail()
        } catch (e: DriveError) {
            assertEquals(DriveError.Kind.FULL, e.kind)
        }
    }

    @Test
    fun stoppingTheJobStopsThePass() {
        host.put(Samples.call("c1"), ByteArray(10))
        val b = DriveBackup(drive, host) { drive.lists > 0 }
        val folder = b.folder(null)!!
        try {
            b.run(folder, keep)
            fail()
        } catch (e: Stopped) {
            assertEquals(0, drive.uploads)
        }
    }

    @Test
    fun stoppingMidUploadAbandonsTheFileAndTheNextRunSendsItWhole() {
        host.put(Samples.call("c1", startedAt = 2), ByteArray(100) { 7 }, Samples.transcript())
        host.put(Samples.call("c2", startedAt = 1), ByteArray(100) { 8 })
        drive.chunk = 10
        var stop = false
        val b = DriveBackup(drive, host) { stop }
        val folder = b.folder(null)!!
        var chunks = 0
        try {
            b.run(folder, keep) { p -> if (p.current > 0f && ++chunks == 3) stop = true }
            fail()
        } catch (e: Stopped) {
            assertEquals(40L, drive.sentBytes)
        }
        assertEquals(1, drive.uploads)
        assertEquals(0, drive.puts)
        assertTrue(drive.files.isEmpty())
        assertNull(host.calls["c1"]!!.drive?.audioId)
        assertNull(host.calls["c2"]!!.drive?.audioId)

        val again = DriveBackup(drive, host).run(folder, keep)
        assertEquals(0, again.failed)
        assertEquals(2, drive.ofKind(DriveNames.AUDIO).size)
        assertEquals(100L, host.calls["c1"]!!.drive!!.audioBytes)
        assertEquals(100L, host.calls["c2"]!!.drive!!.audioBytes)
    }

    @Test
    fun anUploadWhoseRefWasLostIsNotDuplicated() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        host.update("c1") { it.copy(drive = null) }
        run()
        assertEquals(1, drive.uploads)
        assertEquals(1, drive.ofKind(DriveNames.AUDIO).size)
        assertEquals(1, drive.ofKind(DriveNames.META).size)
        assertTrue(host.calls["c1"]!!.inDrive)
    }

    @Test
    fun aFileDeletedInDriveIsUploadedAgain() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        val old = host.calls["c1"]!!.drive!!.audioId!!
        drive.files.remove(old)
        run()
        assertEquals(2, drive.uploads)
        assertTrue(host.calls["c1"]!!.drive!!.audioId != old)
    }

    @Test
    fun pinnedOnlyBacksUpOnlyPinnedCalls() {
        host.put(Samples.call("c1", startedAt = 1), ByteArray(10))
        host.put(Samples.call("c2", startedAt = 2, pinned = true), ByteArray(10))
        val b = backup()
        b.run(b.folder(null)!!, SyncRules.Options(pinnedOnly = true))
        assertFalse(host.calls["c1"]!!.inDrive)
        assertTrue(host.calls["c2"]!!.inDrive)
    }

    @Test
    fun callsInTheBinAreNotUploaded() {
        host.put(Samples.call("c1").copy(deletedAt = 5), ByteArray(10))
        run()
        assertEquals(0, drive.uploads)
    }

    @Test
    fun aBadUploadIsNeverTakenForTheRecordingAndNeverFreesTheOnlyGoodCopy() {
        val call = Samples.call("c1")
        val good = ByteArray(100) { it.toByte() }
        host.put(call, good, Samples.transcript())
        drive.corruptFor += "c1"
        val first = run(free)
        assertEquals(1, first.failed)
        assertArrayEquals(good, host.file(call).readBytes())
        val afterBad = host.calls["c1"]!!.drive!!
        assertEquals(0L, afterBad.audioBytes)
        assertNull(afterBad.audioMd5)

        host.update("c1") { it.copy(drive = null) }
        host.clock += SyncRules.retryDelay(1) + 1
        val second = run(free)
        assertEquals(1, second.failed)
        assertTrue(host.file(call).isFile)
        assertFalse(host.calls["c1"]!!.audioDeleted)

        drive.corruptFor.clear()
        host.clock += SyncRules.retryDelay(2) + 1
        run(free)
        val audio = drive.ofKind(DriveNames.AUDIO).filter { it.md5 == Sidecar.md5(good) }
        assertEquals(1, audio.size)
        assertTrue(host.calls["c1"]!!.onlyInDrive)
        assertArrayEquals(good, drive.read(host.calls["c1"]!!.drive!!.audioId!!))
    }

    @Test
    fun aRemoteFileOfTheSameSizeButOtherContentIsNotAdopted() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10) { 1 }, Samples.transcript())
        val b = backup()
        val folder = b.folder(null)!!
        drive.put(Upload(null, folder, "stale.ogg", "audio/ogg", DriveNames.audioProps("c1")), ByteArray(10) { 9 })
        b.run(folder, free)
        val copy = host.calls["c1"]!!.drive!!
        assertEquals(Sidecar.md5(ByteArray(10) { 1 }), drive.files[copy.audioId!!]!!.file.md5)
        assertArrayEquals(ByteArray(10) { 1 }, drive.read(copy.audioId!!))
    }

    @Test
    fun theRecordingInThePlayerIsNotRemovedUntilALaterPass() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10), Samples.transcript())
        host.playing += "c1"
        val first = run(free)
        assertTrue(first.deferred)
        assertEquals(0, first.removed)
        assertTrue(host.file(call).isFile)
        host.playing.clear()
        assertEquals(1, run(free).removed)
    }

    @Test
    fun aLocalFileThatNoLongerMatchesDriveIsUploadedBeforeItIsRemoved() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10) { 1 }, Samples.transcript())
        run(keep)
        host.file(call).writeBytes(ByteArray(10) { 2 })
        val result = run(free)
        assertEquals(0, result.removed)
        assertTrue(host.file(call).isFile)
        run(free)
        assertArrayEquals(ByteArray(10) { 2 }, drive.read(host.calls["c1"]!!.drive!!.audioId!!))
        assertTrue(host.calls["c1"]!!.onlyInDrive)
    }

    @Test
    fun aCallThatKeepsFailingBacksOffAndStopsUntilItChangesOrTheUserAsks() {
        val call = Samples.call("c1")
        host.put(call, ByteArray(10), Samples.transcript())
        drive.failFor += "c1"
        var attempts = 0
        repeat(12) {
            val before = drive.uploads
            val result = run(keep)
            attempts += drive.uploads - before
            if (result.retryAt != null) host.clock = result.retryAt!! + 1 else host.clock += 3600_000L
        }
        assertEquals(SyncRules.MAX_FAILURES, attempts)
        assertTrue(SyncRules.stuck(host.calls["c1"]!!.drive))
        assertEquals(1, run(keep).stuck)
        assertEquals(SyncRules.MAX_FAILURES, drive.uploads)

        val b = backup()
        b.run(b.folder(null)!!, keep, manual = true)
        assertEquals(SyncRules.MAX_FAILURES + 1, drive.uploads)

        drive.failFor.clear()
        host.file(call).writeBytes(ByteArray(12))
        run(keep)
        assertTrue(host.calls["c1"]!!.inDrive)
        assertEquals(0, host.calls["c1"]!!.drive!!.failures)
    }

    @Test
    fun aFailedCallIsRetriedAfterItsBackoff() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        drive.failFor += "c1"
        val first = run(keep)
        assertNotNull(first.retryAt)
        drive.failFor.clear()
        assertEquals(0, run(keep).uploaded)
        host.clock = first.retryAt!! + 1
        assertEquals(1, run(keep).uploaded)
    }

    @Test
    fun restorePicksTheCleanRecordingOverABadDuplicate() {
        host.put(Samples.call("c1"), ByteArray(10) { 5 }, Samples.transcript())
        run()
        val folder = drive.folder!!.id
        drive.put(Upload(null, folder, "bad.ogg", "audio/ogg", DriveNames.audioProps("c1")), ByteArray(40) { 7 })
        val phone = FakeHost(temp.newFolder("new-phone"))
        val b = DriveBackup(drive, phone)
        b.restore(b.scan(folder))
        val id = phone.calls["c1"]!!.drive!!.audioId!!
        assertArrayEquals(ByteArray(10) { 5 }, drive.read(id))
    }

    @Test
    fun restoreBringsBackCallsAsDriveOnlyWithTextAndCategory() {
        host.folderList += Folder("f1", "Work", 0)
        host.put(Samples.call("c1").copy(folderId = "f1"), ByteArray(10), Samples.transcript())
        host.put(Samples.call("c2", startedAt = 2_000_000), ByteArray(12), null)
        run()

        val phone = FakeHost(temp.newFolder("new-phone"))
        val b = DriveBackup(drive, phone)
        val folder = b.folder(null, create = false)!!
        val items = b.scan(folder)
        assertEquals(listOf("c2", "c1"), items.map { it.meta.callId })
        val result = b.restore(items)
        assertEquals(2, result.restored)
        assertEquals(0, result.failed)

        val c1 = phone.calls["c1"]!!
        assertTrue(c1.onlyInDrive)
        assertEquals(10L, c1.drive!!.audioBytes)
        assertEquals(Samples.transcript(), phone.transcripts["c1"])
        assertEquals("f1", c1.folderId)
        assertEquals("Work", phone.folderList.single().name)
        assertNull(phone.transcripts["c2"])
        assertEquals(JobState.NONE, phone.calls["c2"]!!.transcript)

        assertTrue(b.scan(folder).isEmpty())
        val again = DriveBackup(drive, phone)
        again.run(folder, keep)
        assertEquals(2, drive.uploads)
        assertEquals(2, drive.puts(DriveNames.META))
        assertEquals(2, drive.puts(DriveNames.TEXT))
        assertEquals(drive.ofKind(DriveNames.TEXT).single { it.callId == "c1" }.id, phone.calls["c1"]!!.drive!!.textId)
    }

    @Test
    fun aDeletedCallInTheBinIsBroughtBackWithItsOwnRecording() {
        host.put(Samples.call("c1"), ByteArray(10) { 4 }, Samples.transcript())
        host.put(Samples.call("c2", startedAt = 2_000_000), ByteArray(12) { 6 }, null)
        run()
        val inDrive = drive.files.keys.toSet()
        host.update("c1") { it.copy(deletedAt = 99, headline = "Edited after the backup") }

        val b = backup()
        val folder = b.folder(null, create = false)!!
        val items = b.scan(folder)
        assertEquals(listOf("c1"), items.map { it.meta.callId })
        assertTrue(items.single().inBin)
        val result = b.restore(items)
        assertEquals(1, result.restored)
        assertEquals(0, result.failed)
        assertTrue(result.toPhone.isEmpty())
        val back = host.calls["c1"]!!
        assertNull(back.deletedAt)
        assertFalse(back.audioDeleted)
        assertEquals("Edited after the backup", back.headline)
        assertArrayEquals(ByteArray(10) { 4 }, host.file(back).readBytes())
        assertEquals(inDrive, drive.files.keys)
        assertTrue(b.scan(folder).isEmpty())
    }

    @Test
    fun aDriveOnlyCallInTheBinComesBackAndIsQueuedForTheDownload() {
        host.put(Samples.call("c1"), ByteArray(10) { 4 }, Samples.transcript())
        run(free)
        assertTrue(host.calls["c1"]!!.onlyInDrive)
        host.update("c1") { it.copy(deletedAt = 99) }

        val b = backup()
        val result = b.restore(b.scan(b.folder(null, create = false)!!))
        assertEquals(1, result.restored)
        assertEquals(listOf("c1"), result.toPhone)
        val back = host.calls["c1"]!!
        assertNull(back.deletedAt)
        assertTrue(back.onlyInDrive)
        assertArrayEquals(ByteArray(10) { 4 }, drive.read(back.drive!!.audioId!!))
    }

    @Test
    fun aCallInTheBinWhoseFileIsGoneIsLinkedToItsRecordingInDrive() {
        host.put(Samples.call("c1"), ByteArray(10) { 4 }, Samples.transcript())
        run()
        val audioId = host.calls["c1"]!!.drive!!.audioId
        host.file(host.calls["c1"]!!).delete()
        host.update("c1") { it.copy(deletedAt = 99, drive = null) }

        val b = backup()
        val result = b.restore(b.scan(b.folder(null, create = false)!!))
        assertEquals(listOf("c1"), result.toPhone)
        val back = host.calls["c1"]!!
        assertNull(back.deletedAt)
        assertTrue(back.onlyInDrive)
        assertEquals(audioId, back.drive!!.audioId)
        assertEquals(10L, back.drive!!.audioBytes)
    }

    @Test
    fun aCallChosenForBackupIsUploadedWithPinnedOnlyAndThenLeftAlone() {
        val pinnedOnly = SyncRules.Options(pinnedOnly = true)
        host.put(Samples.call("c1"), ByteArray(10) { 1 }, Samples.transcript())
        host.put(Samples.call("c2", startedAt = 2_000_000), ByteArray(12) { 2 }, null)
        assertEquals(0, run(pinnedOnly).uploaded)
        host.update("c1", SyncRules::requested)
        assertEquals(1, run(pinnedOnly).uploaded)
        assertEquals(1, drive.uploads)
        assertEquals(1, drive.puts(DriveNames.META))
        assertEquals(1, drive.puts(DriveNames.TEXT))
        val c1 = host.calls["c1"]!!
        assertFalse(c1.drive!!.requested)
        assertTrue(c1.inDrive)
        assertNull(host.calls["c2"]!!.drive)
        host.update("c1") { it.copy(headline = "Changed later") }
        run(pinnedOnly)
        assertEquals(1, drive.puts(DriveNames.META))
        assertEquals(1, drive.puts(DriveNames.TEXT))
    }

    @Test
    fun aChosenCallKeepsItsMarkUntilTheUploadIsVerified() {
        val pinnedOnly = SyncRules.Options(pinnedOnly = true)
        host.put(Samples.call("c1"), ByteArray(10) { 1 }, Samples.transcript())
        host.update("c1", SyncRules::requested)
        drive.corruptFor += "c1"
        val first = backup().let { it.run(it.folder(null)!!, pinnedOnly, manual = true) }
        assertEquals(1, first.failed)
        assertTrue(host.calls["c1"]!!.drive!!.requested)
        drive.corruptFor.clear()
        backup().let { it.run(it.folder(null)!!, pinnedOnly, manual = true) }
        assertFalse(host.calls["c1"]!!.drive!!.requested)
        assertTrue(host.calls["c1"]!!.inDrive)
    }

    @Test
    fun aChosenCallThatIsAlreadyInDriveOnlyLosesItsMark() {
        host.put(Samples.call("c1"), ByteArray(10) { 1 }, Samples.transcript())
        run()
        host.update("c1", SyncRules::requested)
        run(SyncRules.Options(pinnedOnly = true))
        assertEquals(1, drive.uploads)
        assertEquals(1, drive.puts(DriveNames.META))
        assertEquals(1, drive.puts(DriveNames.TEXT))
        assertFalse(host.calls["c1"]!!.drive!!.requested)
    }

    @Test
    fun aChosenCallIsNotRemovedFromThePhoneWhenPinnedOnlyLeftItOut() {
        host.put(Samples.call("c1"), ByteArray(10) { 1 }, Samples.transcript())
        host.update("c1", SyncRules::requested)
        val result = run(SyncRules.Options(pinnedOnly = true, keepOnPhone = false))
        assertEquals(0, result.removed)
        assertTrue(host.file(host.calls["c1"]!!).isFile)
        assertTrue(host.calls["c1"]!!.inDrive)
    }

    @Test
    fun restoreMergesACategoryWithTheSameName() {
        host.folderList += Folder("f1", "Work", 0)
        host.put(Samples.call("c1").copy(folderId = "f1"), ByteArray(10), Samples.transcript())
        run()
        val phone = FakeHost(temp.newFolder("new-phone"))
        phone.folderList += Folder("other", "work", 0)
        val b = DriveBackup(drive, phone)
        b.restore(b.scan(b.folder(null, create = false)!!))
        assertEquals("other", phone.calls["c1"]!!.folderId)
        assertEquals(1, phone.folderList.size)
    }

    @Test
    fun restoreSkipsUnreadableSidecars() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        val meta = drive.ofKind(DriveNames.META).single()
        drive.files[meta.id] = FakeDrive.Stored(meta, "garbage".encodeToByteArray())
        val phone = FakeHost(temp.newFolder("new-phone"))
        val b = DriveBackup(drive, phone)
        val result = b.restore(b.scan(b.folder(null, create = false)!!))
        assertEquals(0, result.restored)
        assertEquals(1, result.failed)
        assertTrue(phone.calls.isEmpty())
    }

    @Test
    fun aRestoredCallDownloadedToThePhoneIsNotUploadedAgain() {
        host.put(Samples.call("c1"), ByteArray(10) { 3 }, Samples.transcript())
        run()
        val phone = FakeHost(temp.newFolder("new-phone"))
        val b = DriveBackup(drive, phone)
        val folder = b.folder(null, create = false)!!
        b.restore(b.scan(folder))
        val restored = phone.calls["c1"]!!
        drive.download(restored.drive!!.audioId!!, phone.file(restored)) {}
        phone.update("c1") { it.copy(audioDeleted = false, drive = it.drive!!.copy(keepLocal = true)) }
        b.run(folder, free)
        assertEquals(1, drive.uploads)
        assertTrue(phone.file(restored).isFile)
    }

    @Test
    fun restoreDropsACategoryThatLooksLikeABuiltInFilter() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        val meta = drive.ofKind(DriveNames.META).single()
        val sidecar = Sidecar.decode(drive.files[meta.id]!!.bytes)!!.copy(category = SidecarCategory(":pinned", "Pinned"))
        drive.files[meta.id] = FakeDrive.Stored(meta, Sidecar.encode(sidecar))
        val phone = FakeHost(temp.newFolder("new-phone"))
        val b = DriveBackup(drive, phone)
        val result = b.restore(b.scan(b.folder(null, create = false)!!))
        assertEquals(1, result.restored)
        assertNull(phone.calls["c1"]!!.folderId)
        assertTrue(phone.folderList.isEmpty())
        assertEquals(Samples.transcript(), phone.transcripts["c1"])
    }

    private fun asBeforeTextFiles() {
        drive.ofKind(DriveNames.TEXT).forEach { drive.files.remove(it.id) }
        host.calls.keys.toList().forEach { id -> host.update(id) { it.copy(drive = it.drive?.copy(textId = null, textOf = null)) } }
    }

    @Test
    fun aReadableTextFileGoesNextToTheRecordingAndTheDetails() {
        host.folderList += Folder("f1", "Work", 0)
        host.put(Samples.call("c1").copy(folderId = "f1"), ByteArray(10), Samples.transcript())
        run()
        val text = drive.ofKind(DriveNames.TEXT).single()
        val meta = drive.ofKind(DriveNames.META).single()
        val audio = drive.ofKind(DriveNames.AUDIO).single()
        assertEquals("c1", text.callId)
        assertEquals(audio.name.removeSuffix(".ogg") + ".txt", text.name)
        assertEquals(meta.name.removeSuffix(".json") + ".txt", text.name)
        assertEquals("text/plain", drive.mimes[text.id])
        assertEquals(meta.md5, text.props[DriveNames.PROP_OF])
        val call = host.calls["c1"]!!
        assertEquals(text.id, call.drive!!.textId)
        assertEquals(call.drive!!.metaMd5, call.drive!!.textOf)
        assertEquals(CallText.render(call, Samples.transcript(), "Work", Samples.english()), drive.text("c1"))
        assertTrue(drive.text("c1")!!.contains("\nCategory: Work\n\nSummary\nTalked about the delivery.\n\nTranscript\n[0:00] Me: Hi, it is me.\n[0:01] Dana: The parcel comes on Monday.\n"))
    }

    @Test
    fun aCallWithoutTranscriptOrSummaryGetsNoTextFile() {
        host.put(Samples.call("c1").copy(transcript = JobState.NONE, summary = null, summaryState = JobState.NONE), ByteArray(10))
        host.put(Samples.call("c2", startedAt = 2_000_000).copy(summary = null, summaryState = JobState.NONE), ByteArray(10), Samples.transcript().copy(segments = emptyList(), silent = true))
        run()
        run()
        assertTrue(drive.ofKind(DriveNames.TEXT).isEmpty())
        assertEquals(0, drive.puts(DriveNames.TEXT))
        assertEquals(2, drive.ofKind(DriveNames.META).size)
        assertNull(host.calls["c1"]!!.drive!!.textId)
    }

    @Test
    fun theTextFileIsRewrittenInPlaceWheneverTheDetailsChange() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        val textId = host.calls["c1"]!!.drive!!.textId
        host.transcripts["c1"] = Samples.transcript().let { it.copy(segments = it.segments + Segment(5000, 6000, Speaker.ME, "See you then."), edited = true) }
        run()
        assertTrue(drive.text("c1")!!.endsWith("[0:05] Me: See you then.\n"))
        host.update("c1") { it.copy(customName = "Courier") }
        run()
        assertTrue(drive.text("c1")!!.startsWith("Courier\n+15550100\n"))
        assertTrue(drive.ofKind(DriveNames.TEXT).single().name.endsWith(" Courier.txt"))
        host.update("c1") { it.copy(pinned = true) }
        run()
        assertEquals(4, drive.puts(DriveNames.META))
        assertEquals(4, drive.puts(DriveNames.TEXT))
        assertEquals(textId, host.calls["c1"]!!.drive!!.textId)
        assertEquals(1, drive.ofKind(DriveNames.TEXT).size)
        assertEquals(1, drive.uploads)
        run()
        assertEquals(4, drive.puts(DriveNames.TEXT))
    }

    @Test
    fun aNewAppLanguageAloneDoesNotRewriteEveryTextFile() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        host.words = Samples.hebrew()
        run()
        assertEquals(1, drive.puts(DriveNames.TEXT))
        host.update("c1") { it.copy(summary = "הלקוח אישר את המשלוח.") }
        run()
        assertEquals(2, drive.puts(DriveNames.TEXT))
        assertTrue(drive.text("c1")!!.contains("\nסיכום\nהלקוח אישר את המשלוח.\n\nתמליל\n[0:00] אני: Hi, it is me.\n[0:01] Dana: The parcel comes on Monday.\n"))
    }

    @Test
    fun aTextFileWithNothingLeftToShowKeepsOnlyTheHeader() {
        host.put(Samples.call("c1").copy(transcript = JobState.NONE), ByteArray(10))
        run()
        assertTrue(drive.text("c1")!!.contains("\nSummary\n"))
        host.update("c1") { it.copy(summary = null, summaryState = JobState.NONE) }
        run()
        assertFalse(drive.text("c1")!!.contains("Summary"))
        assertTrue(drive.text("c1")!!.startsWith("Dana\n+15550100\nDelivery on Monday\nIncoming call\n"))
        assertEquals(1, drive.ofKind(DriveNames.TEXT).size)
    }

    @Test
    fun callsBackedUpBeforeGetTheirTextFileWithoutSendingAnythingElse() {
        host.put(Samples.call("c1"), ByteArray(10) { 1 }, Samples.transcript())
        host.put(Samples.call("c2", startedAt = 2_000_000).copy(transcript = JobState.NONE, summary = null, summaryState = JobState.NONE), ByteArray(12) { 2 })
        host.put(Samples.call("c3", startedAt = 3_000_000).copy(transcript = JobState.NONE), ByteArray(14) { 3 })
        run(free)
        assertTrue(host.calls["c1"]!!.onlyInDrive)
        asBeforeTextFiles()
        val metaPuts = drive.puts(DriveNames.META)
        val result = run(free)
        assertEquals(2, result.uploaded)
        assertEquals(0, result.failed)
        assertEquals(3, drive.uploads)
        assertEquals(metaPuts, drive.puts(DriveNames.META))
        assertEquals(setOf("c1", "c3"), drive.ofKind(DriveNames.TEXT).map { it.callId }.toSet())
        assertEquals(3, drive.ofKind(DriveNames.AUDIO).size)
        assertEquals(4, drive.puts(DriveNames.TEXT))
        run(free)
        assertEquals(4, drive.puts(DriveNames.TEXT))
    }

    @Test
    fun aTextFileThatKeepsFailingBacksOffAndNeverResendsTheRest() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        asBeforeTextFiles()
        drive.failKinds += DriveNames.TEXT
        val first = run()
        assertEquals(1, first.failed)
        assertEquals(1, host.calls["c1"]!!.drive!!.failures)
        val attempts = drive.puts(DriveNames.TEXT)
        val soon = run()
        assertEquals(0, soon.failed)
        assertNotNull(soon.retryAt)
        assertEquals(attempts, drive.puts(DriveNames.TEXT))
        repeat(5) {
            host.clock += 24 * Samples.HOUR
            run()
        }
        assertEquals(SyncRules.MAX_FAILURES, host.calls["c1"]!!.drive!!.failures)
        assertEquals(attempts + SyncRules.MAX_FAILURES - 1, drive.puts(DriveNames.TEXT))
        assertEquals(1, run().stuck)
        assertEquals(1, drive.uploads)
        assertEquals(1, drive.puts(DriveNames.META))
        drive.failKinds.clear()
        backup().let { it.run(it.folder(null)!!, keep, manual = true) }
        assertNotNull(host.calls["c1"]!!.drive!!.textId)
        assertEquals(0, host.calls["c1"]!!.drive!!.failures)
    }

    @Test
    fun aFailingTextFileDoesNotKeepTheRecordingOnThePhone() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        drive.failKinds += DriveNames.TEXT
        val result = run(free)
        assertEquals(1, result.failed)
        assertTrue(host.calls["c1"]!!.onlyInDrive)
        assertNull(host.calls["c1"]!!.drive!!.textId)
        assertNotNull(host.calls["c1"]!!.drive!!.metaId)
    }

    @Test
    fun aTextFileWhoseRefWasLostIsAdoptedNotDuplicated() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        host.update("c1") { it.copy(drive = it.drive!!.copy(textId = null, textOf = null)) }
        run()
        assertEquals(1, drive.puts(DriveNames.TEXT))
        assertEquals(drive.ofKind(DriveNames.TEXT).single().id, host.calls["c1"]!!.drive!!.textId)
    }

    @Test
    fun aTextFileDeletedInDriveIsWrittenAgain() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        run()
        drive.files.remove(host.calls["c1"]!!.drive!!.textId)
        run()
        assertEquals(2, drive.puts(DriveNames.TEXT))
        assertEquals(1, drive.ofKind(DriveNames.TEXT).size)
        assertEquals(1, drive.uploads)
        assertEquals(1, drive.puts(DriveNames.META))
    }

    @Test
    fun restoreIgnoresTextFilesAndNeverReadsThem() {
        host.put(Samples.call("c1"), ByteArray(10), Samples.transcript())
        host.put(Samples.call("c2", startedAt = 2_000_000), ByteArray(12), Samples.transcript())
        run()
        drive.files.remove(host.calls["c2"]!!.drive!!.metaId)
        val texts = drive.ofKind(DriveNames.TEXT).map { it.id }.toSet()
        assertEquals(2, texts.size)

        val phone = FakeHost(temp.newFolder("other-phone"))
        val b = DriveBackup(drive, phone)
        val items = b.scan(b.folder(null, create = false)!!)
        assertEquals(listOf("c1"), items.map { it.meta.callId })
        assertTrue(items.single().audio.all { it.kind == DriveNames.AUDIO })
        assertEquals(DriveBackup.Restored(1, 0), b.restore(items))
        assertTrue(drive.reads.none { it in texts })
        assertEquals(setOf("c1"), phone.calls.keys)
    }

    private fun backedUp(): String {
        host.put(Samples.call("c1"), ByteArray(100) { 1 }, Samples.transcript())
        run()
        host.update("c1") { it.copy(drive = it.drive!!.copy(keepLocal = true)) }
        return host.calls["c1"]!!.drive!!.audioId!!
    }

    @Test
    fun removesOnlyThePhoneCopyOnRequest() {
        val remote = backedUp()
        assertTrue(backup().removeCopy("c1"))
        val call = host.calls["c1"]!!
        assertTrue(call.onlyInDrive)
        assertFalse(call.drive!!.keepLocal)
        assertFalse(host.file(call).exists())
        assertNotNull(drive.files[remote])
        assertNotNull(host.transcripts["c1"])
        assertFalse(backup().removeCopy("c1"))
        assertEquals(0, run().uploaded)
    }

    @Test
    fun keepsThePhoneCopyWhenDriveDoesNotHaveIt() {
        val remote = backedUp()
        val stored = drive.files[remote]!!
        drive.files[remote] = FakeDrive.Stored(stored.file.copy(trashed = true), stored.bytes)
        assertFalse(backup().removeCopy("c1"))
        drive.files[remote] = FakeDrive.Stored(stored.file.copy(md5 = "other"), stored.bytes)
        assertFalse(backup().removeCopy("c1"))
        drive.files.remove(remote)
        assertFalse(backup().removeCopy("c1"))
        val call = host.calls["c1"]!!
        assertTrue(host.file(call).exists())
        assertTrue(call.drive!!.keepLocal)
    }

    @Test
    fun keepsAPhoneCopyThatChangedOrIsInUse() {
        backedUp()
        host.playing += "c1"
        assertFalse(backup().removeCopy("c1"))
        host.playing.clear()
        host.file(host.calls["c1"]!!).writeBytes(ByteArray(100) { 2 })
        assertFalse(backup().removeCopy("c1"))
        host.file(host.calls["c1"]!!).writeBytes(ByteArray(90) { 1 })
        assertFalse(backup().removeCopy("c1"))
        assertTrue(host.file(host.calls["c1"]!!).exists())
    }

    @Test
    fun neverRemovesACallThatWasNotBackedUp() {
        host.put(Samples.call("c1"), ByteArray(100) { 1 }, Samples.transcript())
        assertFalse(backup().removeCopy("c1"))
        assertTrue(host.file(host.calls["c1"]!!).exists())
    }
}
