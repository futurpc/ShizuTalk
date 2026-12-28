package app.shizutalk.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class DriveRestTest {
    private fun refused(location: String?): DriveError.Kind? = try {
        DriveRest.sessionUrl(location)
        null
    } catch (e: DriveError) {
        e.kind
    }

    @Test
    fun acceptsAGoogleUploadSession() {
        val url = "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&upload_id=abc"
        assertEquals(url, DriveRest.sessionUrl(url))
    }

    @Test
    fun refusesASessionOnAnotherHost() {
        listOf(
            "https://evil.example.com/upload/drive/v3/files",
            "http://www.googleapis.com/upload/drive/v3/files",
            "https://www.googleapis.com.evil.example.com/upload/",
            "https://www.googleapis.com/drive/v3/files",
            "",
        ).forEach { if (refused(it) != DriveError.Kind.OTHER) fail(it) }
    }

    @Test
    fun aMissingSessionIsTransient() {
        assertEquals(DriveError.Kind.TRANSIENT, refused(null))
    }
}
