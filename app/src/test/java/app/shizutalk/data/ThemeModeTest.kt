package app.shizutalk.data

import android.app.UiModeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {
    @Test fun unknownOrMissingFollowsTheSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.of(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.of("sepia"))
    }

    @Test fun keysRoundTrip() {
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.of(it.key)) }
    }

    @Test fun onlyAChosenLightThemeForcesLight() {
        assertEquals(listOf(ThemeMode.LIGHT), ThemeMode.entries.filter { it.forcesLight })
    }

    @Test fun recreatesOnlyWhenSwitchingIntoOrOutOfLight() {
        assertTrue(ThemeMode.changesWindowTheme(ThemeMode.SYSTEM, ThemeMode.LIGHT))
        assertTrue(ThemeMode.changesWindowTheme(ThemeMode.LIGHT, ThemeMode.DARK))
        assertFalse(ThemeMode.changesWindowTheme(ThemeMode.SYSTEM, ThemeMode.DARK))
        assertFalse(ThemeMode.changesWindowTheme(ThemeMode.LIGHT, ThemeMode.LIGHT))
    }

    @Test fun mapsToTheAppNightModes() {
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, ThemeMode.SYSTEM.night)
        assertEquals(UiModeManager.MODE_NIGHT_NO, ThemeMode.LIGHT.night)
        assertEquals(UiModeManager.MODE_NIGHT_YES, ThemeMode.DARK.night)
    }
}
