package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.concurrent.thread

class ShareCacheTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val call = CallRecord(id = "c1", startedAt = 1L, durationMs = 600_000, channels = 2, audioFile = "c1.ogg")
    private val name = "ShizuTalk 2026-12-06 12-03.ogg"

    private fun key(c: CallRecord = call, bytes: Long = 1000, variant: String = ShareCache.FULL, n: String = name, quality: Int? = 1) =
        ShareCache.key(c, bytes, variant, n, quality)

    @Test
    fun sameRecordingReusesTheFile() {
        assertTrue(ShareCache.fresh(key(), key(), 500))
    }

    @Test
    fun missingOrEmptyFileIsRebuilt() {
        assertFalse(ShareCache.fresh(null, key(), 500))
        assertFalse(ShareCache.fresh(key(), key(), 0))
    }

    @Test
    fun trimChangesTheKey() {
        val trimmed = call.copy(durationMs = 540_000)
        assertNotEquals(key(), key(trimmed, bytes = 900))
        assertNotEquals(key(), key(bytes = 900))
        assertNotEquals(key(), key(trimmed))
    }

    @Test
    fun convertChangesTheKey() {
        assertNotEquals(key(), key(call.copy(audioFile = "c1.m4a", codec = "aac")))
    }

    @Test
    fun renameQualityAndVariantChangeTheKey() {
        assertNotEquals(key(), key(n = "ShizuTalk 2026-12-06 12-03 Dana.ogg"))
        assertNotEquals(key(), key(quality = 2))
        assertNotEquals(key(variant = ShareCache.M4A_MIX), key(variant = ShareCache.M4A_SIDES))
    }

    @Test
    fun unrelatedEditsKeepTheKey() {
        val edited = call.copy(pinned = true, summary = "s", headline = "h", folderId = "f1", audioUri = "content://x", transcript = JobState.DONE)
        assertEquals(key(), key(edited))
    }

    @Test
    fun oldEntriesAreDropped() {
        val day = 24 * 60 * 60 * 1000L
        val now = 30 * day
        val entries = listOf(
            ShareCache.Entry("old", now - 8 * day, 10),
            ShareCache.Entry("new", now - day, 10),
        )
        assertEquals(listOf("old"), ShareCache.stale(entries, now))
    }

    @Test
    fun overTheCapDropsLeastRecentlyUsedButKeepsCurrent() {
        val now = 1_000_000L
        val entries = listOf(
            ShareCache.Entry("a", now - 300, 60),
            ShareCache.Entry("b", now - 200, 60),
            ShareCache.Entry("c", now - 100, 60),
        )
        assertEquals(listOf("b"), ShareCache.stale(entries, now, maxBytes = 100, keep = setOf("a")).take(1))
        assertEquals(listOf("a", "b"), ShareCache.stale(entries, now, maxBytes = 70))
        assertTrue(ShareCache.stale(entries, now, maxBytes = 1000).isEmpty())
    }

    @Test
    fun busyEntriesAreNeverDropped() {
        val day = 24 * 60 * 60 * 1000L
        val now = 30 * day
        val entries = listOf(
            ShareCache.Entry("busy", now - 8 * day, 500),
            ShareCache.Entry("idle", now - day, 10),
        )
        assertEquals(listOf("idle"), ShareCache.stale(entries, now, maxBytes = 100, keep = setOf("busy")))
    }

    @Test
    fun removeDuringABuildKeepsThePartAndDiscardsTheResult() {
        val root = tmp.newFolder("shares")
        val writing = CountDownLatch(1)
        val finish = CountDownLatch(1)
        var result: File? = File("unset")
        val builder = thread {
            result = ShareCache.get(root, "r1", ShareCache.FULL, "a.ogg", "k") { part ->
                part.writeText("abc")
                writing.countDown()
                finish.await(5, SECONDS)
                part.appendText("def")
                true
            }
        }
        assertTrue(writing.await(5, SECONDS))
        ShareCache.remove(root, "r1")
        assertEquals("abc", File(root, "r1/full/.part").readText())
        finish.countDown()
        builder.join(5_000)
        assertNull(result)
        assertFalse(File(root, "r1").exists())

        val again = ShareCache.get(root, "r1", ShareCache.FULL, "a.ogg", "k") { it.writeText("new"); true }
        assertEquals("new", again?.readText())
    }

    @Test
    fun removeWhenIdleDeletesTheEntry() {
        val root = tmp.newFolder("shares")
        val file = ShareCache.get(root, "r2", ShareCache.FULL, "a.ogg", "k") { it.writeText("abc"); true }
        assertEquals("abc", file?.readText())
        ShareCache.remove(root, "r2")
        assertFalse(File(root, "r2").exists())
    }

    @Test
    fun pruneNeverDeletesAnEntryBeingWritten() {
        val root = tmp.newFolder("shares")
        val writing = CountDownLatch(1)
        val finish = CountDownLatch(1)
        var result: File? = null
        val builder = thread {
            result = ShareCache.get(root, "p1", ShareCache.FULL, "a.ogg", "k") { part ->
                part.writeBytes(ByteArray(100))
                writing.countDown()
                finish.await(5, SECONDS)
                true
            }
        }
        assertTrue(writing.await(5, SECONDS))
        assertNotNull(ShareCache.get(root, "p2", ShareCache.FULL, "b.ogg", "k", maxBytes = 50) { it.writeBytes(ByteArray(10)); true })
        assertTrue(File(root, "p1/full/.part").isFile)
        finish.countDown()
        builder.join(5_000)
        assertEquals(100L, result?.length())

        assertNotNull(ShareCache.get(root, "p3", ShareCache.FULL, "c.ogg", "k", maxBytes = 50) { it.writeBytes(ByteArray(10)); true })
        assertFalse(File(root, "p1").exists())
    }

    @Test
    fun pruneKeepsEveryFileOfAShareInProgress() {
        val root = tmp.newFolder("shares")
        val batch = listOf("b1", "b2", "b3")
        ShareCache.holding(batch) {
            val files = batch.map { id -> ShareCache.get(root, id, ShareCache.FULL, "$id.ogg", "k", maxBytes = 50) { it.writeBytes(ByteArray(40)); true } }
            assertTrue(files.all { it?.isFile == true })
            assertNotNull(ShareCache.get(root, "other", ShareCache.FULL, "o.ogg", "k", maxBytes = 50) { it.writeBytes(ByteArray(40)); true })
            assertTrue(batch.all { File(root, it).exists() })
        }
        ShareCache.holding(listOf("b1")) {
            ShareCache.holding(listOf("b1")) {}
            assertNotNull(ShareCache.get(root, "b4", ShareCache.FULL, "b4.ogg", "k", maxBytes = 50) { it.writeBytes(ByteArray(40)); true })
            assertTrue(File(root, "b1").exists())
        }
        assertNotNull(ShareCache.get(root, "b5", ShareCache.FULL, "b5.ogg", "k", maxBytes = 50) { it.writeBytes(ByteArray(40)); true })
        assertTrue(listOf("b1", "b2", "b3", "other", "b4").none { File(root, it).exists() })
    }
}
