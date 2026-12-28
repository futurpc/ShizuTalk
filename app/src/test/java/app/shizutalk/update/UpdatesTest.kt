package app.shizutalk.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test fun comparesVersions() {
        assertTrue(Updates.newer("v0.2.0", "0.1.0"))
        assertTrue(Updates.newer("0.10.0", "0.9.3"))
        assertTrue(Updates.newer("1.0", "0.99.99"))
        assertFalse(Updates.newer("v0.1.0", "0.1.0"))
        assertFalse(Updates.newer("0.1.0", "0.2.0"))
        assertFalse(Updates.newer("0.2.0-beta", "0.2.0"))
    }

    @Test fun readsReleaseNotes() {
        val body = "The first release.\n\n### What's in it\n- Records **both** sides.\n- Uses `Shizuku`.\n\n### Install\n1. Install Shizuku."
        assertEquals(listOf("Records both sides.", "Uses Shizuku."), Updates.notes(body))
    }

    private val release = """
        ### What's new
        - Much shorter summaries.
        - Hidden numbers mode.

        ### Also new
        - Categories on the Calls page.

        ### Fixed
        - Better speaker separation.

        ### Install
        1. Install Shizuku.
        2. Download `ShizuTalk-0.3.0.apk` below.

        ### Verify the download
        - APK SHA-256: `0ed5dd`
        - Signing certificate SHA-256: `07:DB`

        In some places everyone on a call must agree to be recorded.
    """.trimIndent()

    @Test fun readsTheWholeChangelogBySection() {
        val sections = Updates.changelog(release)
        assertEquals(listOf("What's new", "Also new", "Fixed"), sections.map { it.title })
        assertEquals(listOf("Much shorter summaries.", "Hidden numbers mode."), sections[0].items)
        assertEquals(listOf("Better speaker separation."), sections[2].items)
    }

    @Test fun leavesOutInstallAndVerifySteps() {
        val items = Updates.changelog(release).flatMap { it.items }
        assertFalse(items.any { it.contains("SHA-256") || it.contains("apk") })
    }

    @Test fun shortNotesAreTheFirstFourChanges() {
        assertEquals(
            listOf("Much shorter summaries.", "Hidden numbers mode.", "Categories on the Calls page.", "Better speaker separation."),
            Updates.notes(release),
        )
    }

    @Test fun hidesHashAndCertificateLinesFromAnySection() {
        val body = "### What's new\n- Faster search.\n- APK SHA-256: `0ed5ddbf88a36d9eb43a2fda47c2c3039f6e5481e9c88f17e66fd6b7c5c5a527`\n" +
            "- Signing certificate: 07:DB:F8:DD:30:CA:A4:AF:8F:25:C1:85\n### Fixed\n- A crash."
        assertEquals(listOf("Faster search.", "A crash."), Updates.notes(body))
        assertTrue(Updates.technical("0ed5ddbf88a36d9eb43a2fda47c2c3039f6e5481e9c88f17e66fd6b7c5c5a527"))
        assertFalse(Updates.technical("Record in MP3"))
    }
}
