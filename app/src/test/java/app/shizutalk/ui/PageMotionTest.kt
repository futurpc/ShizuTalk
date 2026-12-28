package app.shizutalk.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMotionTest {
    @Test
    fun openingADeeperPageIsForward() {
        assertFalse(PageMotion.isBack(listOf("tabs", "settingsTab"), listOf("tabs", "settingsTab", "settings:recording")))
    }

    @Test
    fun returningToAShallowerPageIsBack() {
        assertTrue(PageMotion.isBack(listOf("tabs", "settingsTab", "settings:recording"), listOf("tabs", "settingsTab")))
        assertTrue(PageMotion.isBack(listOf("tabs", "call:1", "bin"), listOf("tabs")))
    }

    @Test
    fun replacingAPageAtTheSameDepthIsForward() {
        assertFalse(PageMotion.isBack(listOf("onboarding"), listOf("tabs")))
    }
}
