package app.shizutalk.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAccessTest {
    private val own = "app.shizutalk"

    @Test
    fun acceptsTheAppItself() {
        assertTrue(PlaybackService.allows(own, own, trusted = false))
    }

    @Test
    fun acceptsTrustedControllers() {
        assertTrue(PlaybackService.allows("com.android.systemui", own, trusted = true))
        assertTrue(PlaybackService.allows("com.android.bluetooth", own, trusted = true))
    }

    @Test
    fun acceptsAndroidAuto() {
        assertTrue(PlaybackService.allows("com.google.android.projection.gearhead", own, trusted = false))
        assertTrue(PlaybackService.allows("com.google.android.gms", own, trusted = false))
    }

    @Test
    fun rejectsOtherApps() {
        assertFalse(PlaybackService.allows("com.example.reader", own, trusted = false))
        assertFalse(PlaybackService.allows("app.shizutalk.other", own, trusted = false))
    }
}
