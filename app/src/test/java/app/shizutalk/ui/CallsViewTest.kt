package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import app.shizutalk.search.SearchFilters
import app.shizutalk.access.AccessStatus as Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class CallsViewTest {
    private fun call(id: String, folder: String? = null, pinned: Boolean = false, direction: Direction = Direction.INCOMING) =
        CallRecord(id = id, startedAt = id.hashCode().toLong(), audioFile = "$id.ogg", folderId = folder, pinned = pinned, direction = direction)

    private val calls = listOf(
        call("a", folder = "work"),
        call("b", folder = "home", pinned = true, direction = Direction.OUTGOING),
        call("c", direction = Direction.UNKNOWN),
        call("d", folder = "work", pinned = true),
        call("e", direction = Direction.OUTGOING),
    )

    private fun ids(filter: String?) = CallsView.inFilter(calls, filter).map { it.id }

    @Test fun allShowsEveryCall() {
        assertEquals(listOf("a", "b", "c", "d", "e"), ids(null))
    }

    @Test fun categoryKeepsOnlyItsCallsInOrder() {
        assertEquals(listOf("a", "d"), ids("work"))
        assertEquals(emptyList<String>(), ids("gone"))
    }

    @Test fun incomingAndOutgoingFollowTheCallDirection() {
        assertEquals(listOf("a", "d"), ids(BuiltInFilter.INCOMING.key))
        assertEquals(listOf("b", "e"), ids(BuiltInFilter.OUTGOING.key))
    }

    @Test fun unknownDirectionOnlyShowsUnderAll() {
        assertEquals(false, "c" in ids(BuiltInFilter.INCOMING.key))
        assertEquals(false, "c" in ids(BuiltInFilter.OUTGOING.key))
        assertEquals(true, "c" in ids(null))
    }

    @Test fun pinnedKeepsOnlyPinnedCallsInOrder() {
        assertEquals(listOf("b", "d"), ids(BuiltInFilter.PINNED.key))
    }

    @Test fun builtInFiltersMatchTheSearchDirectionFilter() {
        val search = SearchFilters(direction = Direction.OUTGOING)
        assertEquals(calls.filter(search::accepts), CallsView.inFilter(calls, BuiltInFilter.OUTGOING.key))
    }

    @Test fun builtInKeysNeverLookLikeCategoryIds() {
        BuiltInFilter.entries.forEach { f ->
            assertEquals(f, BuiltInFilter.of(f.key))
            assertEquals(false, f.key.first().isLetterOrDigit())
        }
        assertNull(BuiltInFilter.of("work"))
        assertNull(BuiltInFilter.of(null))
    }

    @Test fun pinnedComeFirstWithinACategory() {
        val (pinned, rest) = CallsView.pinnedFirst(CallsView.inFilter(calls, "work"), "work")
        assertEquals(listOf("d"), pinned.map { it.id })
        assertEquals(listOf("a"), rest.map { it.id })
    }

    @Test fun pinnedComeFirstWithinADirection() {
        val (pinned, rest) = CallsView.pinnedFirst(CallsView.inFilter(calls, BuiltInFilter.OUTGOING.key), BuiltInFilter.OUTGOING.key)
        assertEquals(listOf("b"), pinned.map { it.id })
        assertEquals(listOf("e"), rest.map { it.id })
    }

    @Test fun pinnedFilterListsCallsByDayWithoutAPinnedSection() {
        val key = BuiltInFilter.PINNED.key
        val (pinned, rest) = CallsView.pinnedFirst(CallsView.inFilter(calls, key), key)
        assertEquals(emptyList<String>(), pinned.map { it.id })
        assertEquals(listOf("b", "d"), rest.map { it.id })
    }

    @Test fun selectionInOneCategoryShowsThatCategory() {
        val shared = CallsView.sharedCategory(calls.filter { it.folderId == "work" })
        assertEquals("work", shared.id)
        assertEquals(false, shared.mixed)
    }

    @Test fun selectionWithoutCategoryShowsNoCategory() {
        val shared = CallsView.sharedCategory(calls.filter { it.id == "c" })
        assertNull(shared.id)
        assertEquals(false, shared.mixed)
    }

    @Test fun mixedSelectionShowsNothingChosen() {
        val shared = CallsView.sharedCategory(calls.filter { it.id == "a" || it.id == "b" || it.id == "c" })
        assertNull(shared.id)
        assertEquals(true, shared.mixed)
    }

    @Test fun formatComesFromTheCodecOrTheFile() {
        fun rec(file: String, codec: String? = null) = CallRecord(id = "x", startedAt = 1, endedAt = 2, audioFile = file, codec = codec)
        assertEquals("Opus", CallsView.formatLabel(rec("a.ogg", "opus")))
        assertEquals("AAC", CallsView.formatLabel(rec("a.m4a", "aac")))
        assertEquals("MP3", CallsView.formatLabel(rec("a.mp3")))
        assertEquals("Opus", CallsView.formatLabel(rec("a.ogg")))
        assertEquals("WAV", CallsView.formatLabel(rec("a.wav")))
        assertNull(CallsView.formatLabel(rec("a.ogg").copy(endedAt = 0)))
        assertNull(CallsView.formatLabel(rec("a.ogg").copy(audioDeleted = true)))
    }

    @Test fun ownNoteOnlyWhenTheUserWroteIt() {
        val base = CallRecord(id = "x", startedAt = 1, audioFile = "x.ogg")
        assertEquals(false, CallsView.hasOwnNote(base.copy(headline = "Plumber Tuesday")))
        assertEquals(true, CallsView.hasOwnNote(base.copy(headline = "Ask about the bill", headlineEdited = true)))
        assertEquals(false, CallsView.hasOwnNote(base.copy(headline = null, headlineEdited = true)))
    }

    @Test fun deletePlanSplitsPinnedCalls() {
        val finished = calls.map { it.copy(endedAt = 5) }
        val plan = CallsView.deletePlan(finished, listOf("a", "b", "c"))
        assertEquals(listOf("a", "c"), plan.unpinned)
        assertEquals(listOf("b"), plan.pinned)
        val none = CallsView.deletePlan(finished, listOf("a"))
        assertEquals(emptyList<String>(), none.pinned)
        assertEquals(emptyList<String>(), CallsView.deletePlan(calls, listOf("a")).unpinned)
    }

    @Test fun aDeletedCategoryFallsBackToAll() {
        val folders = listOf(Folder("work", "Work", 0))
        assertEquals("work", CallsView.validFilter("work", folders))
        assertNull(CallsView.validFilter("home", folders))
        assertNull(CallsView.validFilter(null, folders))
    }

    @Test fun builtInFiltersStayValidWithOrWithoutCategories() {
        BuiltInFilter.entries.forEach { f ->
            assertEquals(f.key, CallsView.validFilter(f.key, emptyList()))
            assertEquals(f.key, CallsView.validFilter(f.key, listOf(Folder("work", "Work", 0))))
        }
    }

    @Test fun warningsComeInOrderOfWhatBlocksRecording() {
        assertEquals(HomeWarning.SETUP, CallsView.warning(false, Status.READY, true, true, true, true))
        assertEquals(HomeWarning.SHIZUKU_STOPPED, CallsView.warning(true, Status.NOT_RUNNING, false, true, false, true))
        assertEquals(HomeWarning.SHIZUKU, CallsView.warning(true, Status.NO_PERMISSION, true, true, true, true))
        assertEquals(HomeWarning.SHIZUKU_MISSING, CallsView.warning(true, Status.NOT_INSTALLED, true, true, true, true))
        assertEquals(HomeWarning.SHIZUKU, CallsView.warning(true, Status.TOO_OLD, true, true, true, true))
        assertEquals(HomeWarning.PERMISSION, CallsView.warning(true, Status.READY, false, true, true, true))
        assertEquals(HomeWarning.PERMISSION, CallsView.warning(true, Status.READY, true, false, true, true))
        assertEquals(HomeWarning.SPEECH, CallsView.warning(true, Status.READY, true, true, false, true))
    }

    @Test fun builtInAccessHasItsOwnWarnings() {
        val builtIn = app.shizutalk.access.AccessWay.BUILT_IN
        assertEquals(HomeWarning.BUILT_IN_STOPPED, CallsView.warning(true, Status.NOT_RUNNING, true, true, true, true, builtIn))
        assertEquals(HomeWarning.BUILT_IN_UNPAIRED, CallsView.warning(true, Status.NOT_PAIRED, true, true, true, true, builtIn))
        assertEquals(null, CallsView.warning(true, Status.READY, true, true, true, true, builtIn))
    }

    @Test fun noWarningWhenAllIsWellOrTranscriptsAreOff() {
        assertNull(CallsView.warning(true, Status.READY, true, true, true, true))
        assertNull(CallsView.warning(true, Status.READY, true, true, false, false))
    }

    @Test fun binBadgeHidesWhenTheBinIsEmpty() {
        assertNull(CallsView.binBadge(0, Locale.US))
        assertNull(CallsView.binBadge(-1, Locale.US))
    }

    @Test fun binBadgeCountsUpTo99() {
        assertEquals("1", CallsView.binBadge(1, Locale.US))
        assertEquals("3", CallsView.binBadge(3, Locale.US))
        assertEquals("99", CallsView.binBadge(99, Locale.US))
    }

    @Test fun binBadgeCapsAbove99() {
        assertEquals("99+", CallsView.binBadge(100, Locale.US))
        assertEquals("99+", CallsView.binBadge(12345, Locale.US))
        assertEquals("99+", CallsView.binBadge(250, Locale.forLanguageTag("he")))
    }

    @Test
    fun theSelectionToolbarKeepsFourActionsAndMovesTheRestToMore() {
        val plain = CallsView.selectionBar(backUp = false, download = false, share = false)
        assertEquals(listOf(BarAction.PIN, BarAction.CATEGORY, BarAction.CONVERT, BarAction.DELETE), plain.shown)
        assertEquals(emptyList<BarAction>(), plain.more)

        val backUp = CallsView.selectionBar(backUp = true, download = false, share = false)
        assertEquals(listOf(BarAction.PIN, BarAction.BACK_UP, BarAction.DELETE), backUp.shown)
        assertEquals(listOf(BarAction.CATEGORY, BarAction.CONVERT), backUp.more)

        val download = CallsView.selectionBar(backUp = false, download = true, share = false)
        assertEquals(listOf(BarAction.PIN, BarAction.DOWNLOAD, BarAction.DELETE), download.shown)
        assertEquals(listOf(BarAction.CATEGORY, BarAction.CONVERT), download.more)

        val both = CallsView.selectionBar(backUp = true, download = true, share = false)
        assertEquals(listOf(BarAction.PIN, BarAction.DOWNLOAD, BarAction.DELETE), both.shown)
        assertEquals(listOf(BarAction.BACK_UP, BarAction.CATEGORY, BarAction.CONVERT), both.more)

        val noConvert = CallsView.selectionBar(backUp = false, download = false, convert = false, share = false)
        assertEquals(listOf(BarAction.PIN, BarAction.CATEGORY, BarAction.DELETE), noConvert.shown)
        assertEquals(emptyList<BarAction>(), noConvert.more)
    }

    @Test
    fun shareSitsInTheToolbarNextToPin() {
        val few = CallsView.selectionBar(backUp = false, download = false, convert = false)
        assertEquals(listOf(BarAction.PIN, BarAction.SHARE, BarAction.CATEGORY, BarAction.DELETE), few.shown)
        assertEquals(emptyList<BarAction>(), few.more)

        val plain = CallsView.selectionBar(backUp = false, download = false)
        assertEquals(listOf(BarAction.PIN, BarAction.SHARE, BarAction.DELETE), plain.shown)
        assertEquals(listOf(BarAction.CATEGORY, BarAction.CONVERT), plain.more)

        val drive = CallsView.selectionBar(backUp = true, download = true)
        assertEquals(listOf(BarAction.PIN, BarAction.SHARE, BarAction.DELETE), drive.shown)
        assertEquals(listOf(BarAction.DOWNLOAD, BarAction.BACK_UP, BarAction.CATEGORY, BarAction.CONVERT), drive.more)

        val copies = CallsView.selectionBar(backUp = true, download = false, removeCopy = true)
        assertEquals(listOf(BarAction.PIN, BarAction.SHARE, BarAction.DELETE), copies.shown)
        assertEquals(listOf(BarAction.BACK_UP, BarAction.CATEGORY, BarAction.CONVERT, BarAction.REMOVE_COPY), copies.more)
    }

    @Test
    fun onlyFinishedCallsWithAudioOnThePhoneAreShared() {
        val calls = listOf(
            call("local").copy(endedAt = 2L),
            call("drive").copy(endedAt = 2L, audioDeleted = true),
            call("live"),
        )
        assertEquals(listOf("local"), CallsView.shareable(calls).map { it.id })
    }

    @Test
    fun transcribingSeveralCallsSitsInTheMoreMenu() {
        val few = CallsView.selectionBar(backUp = false, download = false, convert = false, transcribe = true)
        assertEquals(listOf(BarAction.PIN, BarAction.SHARE, BarAction.DELETE), few.shown)
        assertEquals(listOf(BarAction.CATEGORY, BarAction.TRANSCRIBE), few.more)

        val noShare = CallsView.selectionBar(backUp = false, download = false, convert = false, share = false, transcribe = true)
        assertEquals(listOf(BarAction.PIN, BarAction.CATEGORY, BarAction.DELETE), noShare.shown)
        assertEquals(listOf(BarAction.TRANSCRIBE), noShare.more)

        val drive = CallsView.selectionBar(backUp = true, download = true, removeCopy = true, transcribe = true)
        assertEquals(listOf(BarAction.PIN, BarAction.SHARE, BarAction.DELETE), drive.shown)
        assertEquals(
            listOf(BarAction.DOWNLOAD, BarAction.BACK_UP, BarAction.CATEGORY, BarAction.CONVERT, BarAction.REMOVE_COPY, BarAction.TRANSCRIBE),
            drive.more,
        )
    }
}
