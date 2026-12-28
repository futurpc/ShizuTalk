package app.shizutalk.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadinessTest {
    @Test fun pixel8AndNewerAreSupported() {
        assertTrue(isSupportedPixel("Google", "Pixel 8"))
        assertTrue(isSupportedPixel("Google", "Pixel 8a"))
        assertTrue(isSupportedPixel("Google", "Pixel 9 Pro XL"))
        assertTrue(isSupportedPixel("Google", "Pixel 10 Pro Fold"))
    }

    @Test fun olderPixelsAndOtherPhonesAreNot() {
        assertFalse(isSupportedPixel("Google", "Pixel 7a"))
        assertFalse(isSupportedPixel("Google", "Pixel Fold"))
        assertFalse(isSupportedPixel("samsung", "SM-S928B"))
        assertFalse(isSupportedPixel("Google", "sdk_gphone64_arm64"))
    }
}
