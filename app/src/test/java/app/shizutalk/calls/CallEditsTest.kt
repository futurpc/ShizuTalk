package app.shizutalk.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallEditsTest {
    @Test
    fun opusCopyIgnoresQuality() {
        assertNull(CallEdits.shareQuality(2, "ogg", 3))
        assertNull(CallEdits.shareQuality(1, "m4a", 3))
        assertEquals(3, CallEdits.shareQuality(2, "m4a", 3))
        assertEquals(3, CallEdits.shareQuality(2, "mp3", 3))
    }
}
