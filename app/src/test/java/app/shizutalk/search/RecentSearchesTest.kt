package app.shizutalk.search

import app.shizutalk.drive.MemoryPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchesTest {
    @Test
    fun newestComesFirstAndOnlyFiveAreKept() {
        val recent = RecentSearches(MemoryPrefs())
        listOf("one", "two", "three", "four", "five", "six").forEach(recent::add)
        assertEquals(listOf("six", "five", "four", "three", "two"), recent.items.value)
    }

    @Test
    fun searchingAgainMovesItToTheTopWithoutADuplicate() {
        val recent = RecentSearches(MemoryPrefs())
        recent.add("theme")
        recent.add("drive")
        recent.add("  Theme ")
        assertEquals(listOf("Theme", "drive"), recent.items.value)
    }

    @Test
    fun blankQueriesAreIgnoredAndSpacesTidied() {
        val recent = RecentSearches(MemoryPrefs())
        recent.add("   ")
        recent.add("")
        recent.add("app   lock\n")
        assertEquals(listOf("app lock"), recent.items.value)
    }

    @Test
    fun theListSurvivesARestartAndClearEmptiesIt() {
        val prefs = MemoryPrefs()
        RecentSearches(prefs).apply {
            add("wifi")
            add("הקלטה")
        }
        val again = RecentSearches(prefs)
        assertEquals(listOf("הקלטה", "wifi"), again.items.value)
        again.clear()
        assertEquals(emptyList<String>(), again.items.value)
        assertEquals(emptyList<String>(), RecentSearches(prefs).items.value)
    }

    @Test
    fun mergedKeepsTheOrderOfTheRest() {
        assertEquals(listOf("b", "a", "c"), RecentSearches.merged(listOf("a", "b", "c"), "b"))
        assertEquals(listOf("a", "b"), RecentSearches.merged(listOf("a", "b"), " "))
    }
}
