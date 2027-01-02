package app.shizutalk.drive

import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.WordTime
import app.shizutalk.data.WordTimes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SidecarTest {
    private val folders = listOf(Folder("f1", "Work", 0))
    private val call = Samples.call("20261206-101500", pinned = true).copy(folderId = "f1", customName = "Courier", headlineEdited = true)

    @Test
    fun carriesEverythingARestoreNeeds() {
        val text = Sidecar.encode(Sidecar.of(call, Samples.transcript(), folders)).decodeToString()
        val o = Json.parseToJsonElement(text).jsonObject
        listOf(
            "format", "version", "id", "number", "contactName", "customName", "direction", "startedAt", "endedAt", "durationMs",
            "audioFile", "codec", "transcript", "summary", "description", "category", "pinned",
        ).forEach { assertTrue("missing $it", o.containsKey(it)) }
        assertEquals("\"shizutalk-call\"", o["format"].toString())
        assertTrue(text.contains("The parcel comes on Monday."))
        assertTrue(text.contains("\"Work\""))
    }

    @Test
    fun roundTripGivesTheSameBytes() {
        val bytes = Sidecar.encode(Sidecar.of(call, Samples.transcript(), folders))
        val decoded = Sidecar.decode(bytes)!!
        val meta = RemoteFile("m1", size = bytes.size.toLong(), md5 = Sidecar.md5(bytes), props = DriveNames.metaProps(call.id))
        val audio = RemoteFile("a1", size = 1234, props = DriveNames.audioProps(call.id))
        val restored = decoded.toRecord(audio, meta, Sidecar.md5(bytes), "f1")
        val again = Sidecar.encode(Sidecar.of(restored, decoded.transcript, folders))
        assertArrayEquals(bytes, again)
    }

    @Test
    fun wordTimesGoToDriveAndBack() {
        val words = WordTimes.encode(listOf(WordTime(0, 3, 100, 300), WordTime(4, 10, 300, 900)))
        val t = Samples.transcript().let { it.copy(segments = it.segments.map { s -> s.copy(text = "The parcel", words = words) }) }
        val bytes = Sidecar.encode(Sidecar.of(call, t, folders))
        assertEquals(t, Sidecar.decode(bytes)!!.transcript)
        assertEquals(t.segments.size, Regex("\"words\": \"3,10 6,20,60\"").findAll(bytes.decodeToString()).count())
    }

    @Test
    fun aCallWithoutWordTimesIsNotUploadedAgain() {
        assertTrue("words" !in Sidecar.encode(Sidecar.of(call, Samples.transcript(), folders)).decodeToString())
    }

    @Test
    fun restoredRecordIsOnlyInDrive() {
        val bytes = Sidecar.encode(Sidecar.of(call, Samples.transcript(), folders))
        val decoded = Sidecar.decode(bytes)!!
        val meta = RemoteFile("m1", md5 = Sidecar.md5(bytes))
        val restored = decoded.toRecord(RemoteFile("a1", size = 1234), meta, Sidecar.md5(bytes), "f1")
        assertTrue(restored.audioDeleted)
        assertTrue(restored.onlyInDrive)
        assertEquals("a1", restored.drive?.audioId)
        assertEquals(1234L, restored.drive?.audioBytes)
        assertEquals(call.audioFile, restored.drive?.audioFile)
        assertEquals("m1", restored.drive?.metaId)
        assertEquals(JobState.DONE, restored.transcript)
        assertEquals(JobState.DONE, restored.summaryState)
        assertEquals(Direction.INCOMING, restored.direction)
        assertEquals(call.title, restored.title)
        assertEquals(call.headline, restored.headline)
        assertTrue(restored.pinned)
    }

    @Test
    fun withoutAudioInDriveTheCallKeepsItsText() {
        val bytes = Sidecar.encode(Sidecar.of(call, null, emptyList()))
        val restored = Sidecar.decode(bytes)!!.toRecord(null, RemoteFile("m1"), Sidecar.md5(bytes), null)
        assertTrue(restored.audioDeleted)
        assertTrue(!restored.onlyInDrive)
        assertNull(restored.drive?.audioId)
        assertEquals(JobState.NONE, restored.transcript)
    }

    @Test
    fun md5ChangesWithTheTranscript() {
        val a = Sidecar.md5(Sidecar.encode(Sidecar.of(call, Samples.transcript(), folders)))
        val edited = Samples.transcript().let { it.copy(segments = it.segments.dropLast(1), edited = true) }
        val b = Sidecar.md5(Sidecar.encode(Sidecar.of(call, edited, folders)))
        assertNotEquals(a, b)
        assertEquals(a, Sidecar.md5(Sidecar.encode(Sidecar.of(call, Samples.transcript(), folders))))
    }

    @Test
    fun md5MatchesTheKnownValue() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Sidecar.md5("abc".encodeToByteArray()))
    }

    @Test
    fun ignoresFieldsFromNewerVersions() {
        val text = Sidecar.encode(Sidecar.of(call, null, folders)).decodeToString().replaceFirst("{", "{\"futureField\": [1, 2],")
        assertEquals(call.id, Sidecar.decode(text.encodeToByteArray())?.id)
    }

    @Test
    fun rejectsFilesThatAreNotSidecars() {
        assertNull(Sidecar.decode("not json".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"id":"x","startedAt":1,"audioFile":"x.ogg"}""".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"format":"other","id":"x","startedAt":1,"audioFile":"x.ogg"}""".encodeToByteArray()))
    }

    @Test
    fun rejectsPathsInIdsAndFileNames() {
        assertNull(Sidecar.decode("""{"format":"shizutalk-call","id":"../x","startedAt":1,"audioFile":"x.ogg"}""".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"format":"shizutalk-call","id":"x","startedAt":1,"audioFile":"../../shared_prefs/settings.xml"}""".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"format":"shizutalk-call","id":"x","startedAt":1,"audioFile":".hidden"}""".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"format":"shizutalk-call","id":"x","startedAt":1,"audioFile":"folders.json"}""".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"format":"shizutalk-call","id":"x","startedAt":1,"audioFile":"x.json"}""".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"format":"shizutalk-call","id":"x","startedAt":1,"audioFile":"y.ogg"}""".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"format":"shizutalk-call","id":"x","startedAt":1,"audioFile":"../x.ogg"}""".encodeToByteArray()))
        assertNull(Sidecar.decode("""{"format":"shizutalk-call","id":"x","startedAt":1,"audioFile":"x.transcript.json"}""".encodeToByteArray()))
        assertEquals("x.m4a", Sidecar.decode("""{"format":"shizutalk-call","id":"x","startedAt":1,"audioFile":"x.m4a"}""".encodeToByteArray())?.audioFile)
    }

    private fun decoded(change: (Sidecar) -> Sidecar): Sidecar? =
        Sidecar.decode(Sidecar.encode(change(Sidecar.of(call, Samples.transcript(), folders))))

    @Test
    fun keepsAValidCategory() {
        assertEquals(SidecarCategory("f1", "Work"), decoded { it }?.category)
    }

    @Test
    fun dropsAnUnsafeCategoryButKeepsTheCall() {
        listOf(
            SidecarCategory(":pinned", "Pinned"),
            SidecarCategory(":incoming", "Incoming"),
            SidecarCategory("../calls", "Work"),
            SidecarCategory("", "Work"),
            SidecarCategory("a b", "Work"),
            SidecarCategory("x".repeat(81), "Work"),
            SidecarCategory("f2", "   "),
        ).forEach { bad ->
            val restored = decoded { it.copy(category = bad) }
            assertNotNull(bad.toString(), restored)
            assertNull(bad.toString(), restored!!.category)
            assertEquals(call.id, restored.id)
            assertEquals(Samples.transcript(), restored.transcript)
        }
    }

    @Test
    fun capsOversizedText() {
        val huge = "x".repeat(100_000)
        val t = Samples.transcript().let { it.copy(segments = it.segments + Segment(5000, 6000, Speaker.THEM, huge)) }
        val restored = decoded {
            it.copy(
                contactName = huge, customName = huge, number = huge, description = huge, summary = huge + huge,
                category = SidecarCategory("f1", huge), transcript = t,
            )
        }!!
        assertEquals(Sidecar.MAX_NAME, restored.contactName!!.length)
        assertEquals(Sidecar.MAX_NAME, restored.customName!!.length)
        assertEquals(Sidecar.MAX_NAME, restored.number!!.length)
        assertEquals(Sidecar.MAX_NAME, restored.category!!.name.length)
        assertEquals(Sidecar.MAX_DESCRIPTION, restored.description!!.length)
        assertEquals(Sidecar.MAX_SUMMARY, restored.summary!!.length)
        assertEquals(Sidecar.MAX_LINE, restored.transcript!!.segments.last().text.length)
        assertEquals(Samples.transcript().segments, restored.transcript!!.segments.dropLast(1))
    }

    @Test
    fun capsATranscriptWithTooManyLines() {
        val line = "y".repeat(Sidecar.MAX_LINE)
        val t = Samples.transcript().copy(segments = List(100) { Segment(it * 1000L, it * 1000L + 900, Speaker.ME, line) })
        val restored = decoded { it.copy(transcript = t) }!!.transcript!!
        assertTrue(restored.segments.size < 100)
        assertTrue(restored.segments.sumOf { it.text.length + 1 } <= Sidecar.MAX_TRANSCRIPT)
        assertEquals(t.segments.take(restored.segments.size), restored.segments)
    }

    @Test
    fun aLongRealTranscriptStaysIntact() {
        val words = "The parcel comes on Monday and we will call again after lunch to confirm the time."
        val t = Samples.transcript().copy(segments = List(4000) { Segment(it * 3000L, it * 3000L + 2500, if (it % 2 == 0) Speaker.ME else Speaker.THEM, words) })
        val bytes = Sidecar.encode(Sidecar.of(call, t, folders))
        assertEquals(t, Sidecar.decode(bytes)!!.transcript)
        assertArrayEquals(bytes, Sidecar.encode(Sidecar.decode(bytes)!!))
    }
}
