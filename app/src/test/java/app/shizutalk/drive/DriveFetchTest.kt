package app.shizutalk.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DriveFetchTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun forgetRemovesOnlyThatCallsFiles() {
        val dir = temp.newFolder("drive")
        val mine = File(dir, "20261206-101500.ogg").apply { writeText("a") }
        val part = File(dir, "20261206-101500.m4a.part").apply { writeText("b") }
        val other = File(dir, "20261206-101501.ogg").apply { writeText("c") }
        val longer = File(dir, "20261206-101500-2.ogg").apply { writeText("d") }
        DriveFetch.forget(dir, "20261206-101500")
        assertFalse(mine.exists())
        assertFalse(part.exists())
        assertTrue(other.exists())
        assertTrue(longer.exists())
    }

    @Test
    fun forgetOnAMissingFolderDoesNothing() {
        DriveFetch.forget(File(temp.root, "none"), "x")
    }

    @Test
    fun aKnownSizeIsTheLimit() {
        assertEquals(1234L, DriveFetch.limit(1234L, 10_000L))
    }

    @Test
    fun refusesWhatDoesNotFitOrIsHuge() {
        assertNull(DriveFetch.limit(20_000L, 10_000L))
        assertNull(DriveFetch.limit(DriveFetch.MAX_BYTES + 1, Long.MAX_VALUE))
        assertEquals(DriveFetch.MAX_BYTES, DriveFetch.limit(DriveFetch.MAX_BYTES, Long.MAX_VALUE))
    }

    @Test
    fun anUnknownSizeIsCappedByFreeSpaceAndTheCeiling() {
        assertEquals(10_000L, DriveFetch.limit(0L, 10_000L))
        assertEquals(DriveFetch.MAX_BYTES, DriveFetch.limit(0L, Long.MAX_VALUE))
    }
}
