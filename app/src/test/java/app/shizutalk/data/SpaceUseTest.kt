package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class SpaceUseTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun emptyKindsAreLeftOutButCallsStay() {
        val use = SpaceUse(mapOf(SpaceKind.OTHER to 50L, SpaceKind.BIN to 0L, SpaceKind.SEARCH to -4L))
        assertEquals(listOf(SpaceKind.CALLS to 0L, SpaceKind.OTHER to 50L), use.parts)
        assertEquals(50L, use.total)
        assertEquals(listOf(SpaceKind.OTHER to 1f), use.shares())
        assertTrue(SpaceUse(emptyMap()).shares().isEmpty())
    }

    @Test
    fun aSmallPartIsStillVisible() {
        val shares = SpaceUse(mapOf(SpaceKind.CALLS to 1L, SpaceKind.SUMMARIES to 3_000_000_000L)).shares(0.01f).toMap()
        assertEquals(0.01f, shares.getValue(SpaceKind.CALLS))
        assertEquals(1f, shares.getValue(SpaceKind.SUMMARIES), 0.001f)
    }

    @Test
    fun foldersAreCountedOnceAndLinksAreNotFollowed() {
        val root = temp.newFolder("root")
        File(root, "a").writeBytes(ByteArray(10))
        File(root, "sub").mkdirs()
        File(root, "sub/b").writeBytes(ByteArray(5))
        val outside = temp.newFolder("outside")
        File(outside, "big").writeBytes(ByteArray(1000))
        Files.createSymbolicLink(File(root, "link").toPath(), outside.toPath())
        assertEquals(15L, SpaceUse.sizeOf(root))
        assertEquals(0L, SpaceUse.sizeOf(File(root, "missing")))
    }
}
