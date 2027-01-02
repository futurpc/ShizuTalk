package app.shizutalk.data

import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRecordMigrationTest {
    private val json = CallStore.json

    private val stored13 = """
        {"id":"20261130-091500","startedAt":1764494100000,"endedAt":1764494400000,"durationMs":300000,
        "number":"+15550100","name":"Dana","direction":"OUTGOING","audioFile":"20261130-091500.ogg","codec":"opus",
        "captureMode":1,"channels":2,"peakLeft":0.5,"peakRight":0.4,"transcript":"DONE","summary":"Talked.",
        "summaryState":"DONE","summaryAt":1764494500000,"folderId":"fabc","pinned":true,"sideBalanceDb":1.5,
        "headline":"Delivery","audioUri":"content://tree/doc","importKey":"k"}
    """.trimIndent()

    @Test
    fun aCallSavedByVersion13ReadsWithoutADriveCopy() {
        val call = json.decodeFromString(CallRecord.serializer(), stored13)
        assertNull(call.drive)
        assertFalse(call.inDrive)
        assertFalse(call.onlyInDrive)
        assertEquals("Dana", call.name)
        assertEquals(Direction.OUTGOING, call.direction)
        assertEquals(JobState.DONE, call.transcript)
        assertEquals("content://tree/doc", call.audioUri)
        assertTrue(call.pinned)
        assertEquals(1.5f, call.sideBalanceDb)
    }

    @Test
    fun aCallWithoutDriveIsSavedExactlyAsBefore() {
        val call = json.decodeFromString(CallRecord.serializer(), stored13)
        val text = json.encodeToString(CallRecord.serializer(), call)
        assertFalse(text.contains("drive"))
        assertEquals(call, json.decodeFromString(CallRecord.serializer(), text))
    }

    @Test
    fun theLanguageAskedForIsKeptWhileACallWaitsAndIsNotWrittenOtherwise() {
        val call = json.decodeFromString(CallRecord.serializer(), stored13)
        assertFalse(json.encodeToString(CallRecord.serializer(), call).contains("askedLanguage"))
        val waiting = call.copy(transcript = JobState.QUEUED, askedLanguage = "es")
        assertEquals(waiting, json.decodeFromString(CallRecord.serializer(), json.encodeToString(CallRecord.serializer(), waiting)))
    }

    @Test
    fun theDriveCopyRoundTrips() {
        val call = json.decodeFromString(CallRecord.serializer(), stored13)
            .copy(audioDeleted = true, audioUri = null, drive = DriveCopy("a1", 1234, "20261130-091500.ogg", "m1", "md5", keepLocal = true))
        val back = json.decodeFromString(CallRecord.serializer(), json.encodeToString(CallRecord.serializer(), call))
        assertEquals(call, back)
        assertTrue(back.onlyInDrive)
    }

    @Test
    fun aDriveCopyFromVersion14ReadsWithoutTheBackupMark() {
        val stored = stored13.removeSuffix("}") + ",\"drive\":{\"audioId\":\"a1\",\"audioBytes\":1234,\"metaId\":\"m1\",\"keepLocal\":true}}"
        val call = json.decodeFromString(CallRecord.serializer(), stored)
        assertEquals(DriveCopy(audioId = "a1", audioBytes = 1234, metaId = "m1", keepLocal = true), call.drive)
        assertFalse(call.drive!!.requested)
        assertFalse(json.encodeToString(CallRecord.serializer(), call).contains("requested"))
        val chosen = call.copy(drive = call.drive!!.copy(requested = true))
        assertEquals(chosen, json.decodeFromString(CallRecord.serializer(), json.encodeToString(CallRecord.serializer(), chosen)))
    }

    @Serializable
    private data class OlderCallRecord(val id: String, val startedAt: Long, val audioFile: String, val audioDeleted: Boolean = false)

    @Test
    fun anOlderVersionStillReadsACallWithADriveCopy() {
        val call = CallRecord(id = "c1", startedAt = 1, audioFile = "c1.ogg", audioDeleted = true, drive = DriveCopy(audioId = "a1"))
        val older = json.decodeFromString(OlderCallRecord.serializer(), json.encodeToString(CallRecord.serializer(), call))
        assertEquals("c1", older.id)
        assertTrue(older.audioDeleted)
    }

    @Test
    fun aDriveCopyFromVersion17ReadsWithoutATextFile() {
        val stored = stored13.removeSuffix("}") +
            ",\"drive\":{\"audioId\":\"a1\",\"audioBytes\":1234,\"audioFile\":\"20261130-091500.ogg\",\"metaId\":\"m1\",\"metaMd5\":\"md5\",\"audioMd5\":\"am\",\"failures\":2,\"failedAt\":9,\"failedOn\":\"sig\",\"requested\":true}}"
        val call = json.decodeFromString(CallRecord.serializer(), stored)
        assertEquals(
            DriveCopy(audioId = "a1", audioBytes = 1234, audioFile = "20261130-091500.ogg", metaId = "m1", metaMd5 = "md5", audioMd5 = "am", failures = 2, failedAt = 9, failedOn = "sig", requested = true),
            call.drive,
        )
        assertNull(call.drive!!.textId)
        assertNull(call.drive!!.textOf)
        val again = json.encodeToString(CallRecord.serializer(), call)
        assertFalse(again.contains("textId"))
        assertFalse(again.contains("textOf"))
    }

    @Test
    fun theTextFileRefRoundTrips() {
        val call = json.decodeFromString(CallRecord.serializer(), stored13).copy(drive = DriveCopy(audioId = "a1", metaId = "m1", metaMd5 = "md5", textId = "t1", textOf = "md5"))
        val back = json.decodeFromString(CallRecord.serializer(), json.encodeToString(CallRecord.serializer(), call))
        assertEquals(call, back)
        assertEquals("t1", back.drive!!.textId)
    }

    @Serializable
    private data class DriveCopy17(val audioId: String? = null, val metaId: String? = null, val metaMd5: String? = null, val requested: Boolean = false)

    @Serializable
    private data class CallRecord17(val id: String, val startedAt: Long, val audioFile: String, val drive: DriveCopy17? = null)

    @Test
    fun version17StillReadsACallWithATextFileRef() {
        val call = CallRecord(id = "c1", startedAt = 1, audioFile = "c1.ogg", drive = DriveCopy(audioId = "a1", metaId = "m1", metaMd5 = "md5", requested = true, textId = "t1", textOf = "md5"))
        val older = json.decodeFromString(CallRecord17.serializer(), json.encodeToString(CallRecord.serializer(), call))
        assertEquals(DriveCopy17("a1", "m1", "md5", requested = true), older.drive)
    }
}
