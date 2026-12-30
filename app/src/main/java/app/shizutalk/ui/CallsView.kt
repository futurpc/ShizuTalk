package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import app.shizutalk.search.SearchFilters
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.AccessWay
import java.util.Locale

enum class HomeWarning { SETUP, SHIZUKU_MISSING, SHIZUKU_STOPPED, SHIZUKU, BUILT_IN_UNPAIRED, BUILT_IN_STOPPED, PERMISSION, SPEECH }

enum class BarAction { PIN, SHARE, BACK_UP, DOWNLOAD, CATEGORY, CONVERT, REMOVE_COPY, TRANSCRIBE, DELETE }

enum class BuiltInFilter(val key: String, private val search: SearchFilters?) {
    INCOMING(":incoming", SearchFilters(direction = Direction.INCOMING)),
    OUTGOING(":outgoing", SearchFilters(direction = Direction.OUTGOING)),
    PINNED(":pinned", null);

    fun accepts(call: CallRecord): Boolean = search?.accepts(call) ?: call.pinned

    companion object {
        fun of(key: String?): BuiltInFilter? = entries.firstOrNull { it.key == key }
    }
}

object CallsView {
    fun inFilter(calls: List<CallRecord>, filter: String?): List<CallRecord> {
        if (filter == null) return calls
        val accepts = BuiltInFilter.of(filter)?.let { it::accepts } ?: SearchFilters(category = filter)::accepts
        return calls.filter(accepts)
    }

    fun pinnedFirst(calls: List<CallRecord>, filter: String? = null): Pair<List<CallRecord>, List<CallRecord>> =
        if (filter == BuiltInFilter.PINNED.key) emptyList<CallRecord>() to calls else calls.partition { it.pinned }

    fun byDay(calls: List<CallRecord>, day: (CallRecord) -> String): List<Pair<String, List<CallRecord>>> {
        val groups = mutableListOf<Pair<String, MutableList<CallRecord>>>()
        calls.forEach { call ->
            val label = day(call)
            val last = groups.lastOrNull()
            if (last != null && last.first == label) last.second.add(call) else groups.add(label to mutableListOf(call))
        }
        return groups
    }

    data class SharedCategory(val id: String?, val mixed: Boolean)

    fun sharedCategory(calls: List<CallRecord>): SharedCategory {
        val ids = calls.map { it.folderId }.distinct()
        return if (ids.size == 1) SharedCategory(ids.first(), false) else SharedCategory(null, ids.size > 1)
    }

    data class SelectionBar(val shown: List<BarAction>, val more: List<BarAction>)

    fun selectionBar(
        backUp: Boolean,
        download: Boolean,
        convert: Boolean = true,
        share: Boolean = true,
        removeCopy: Boolean = false,
        transcribe: Boolean = false,
    ): SelectionBar {
        val all = listOfNotNull(
            BarAction.PIN,
            BarAction.SHARE.takeIf { share },
            BarAction.DOWNLOAD.takeIf { download },
            BarAction.BACK_UP.takeIf { backUp },
            BarAction.CATEGORY,
            BarAction.CONVERT.takeIf { convert },
            BarAction.REMOVE_COPY.takeIf { removeCopy },
            BarAction.TRANSCRIBE.takeIf { transcribe },
            BarAction.DELETE,
        )
        if (all.size <= MAX_SHOWN && !transcribe) return SelectionBar(all, emptyList())
        val shown = listOf(BarAction.PIN, all[1], BarAction.DELETE)
        return SelectionBar(shown, all - shown.toSet())
    }

    private const val MAX_SHOWN = 4

    fun shareable(calls: List<CallRecord>): List<CallRecord> = calls.filter { !it.audioDeleted && !it.inProgress }

    data class DeletePlan(val unpinned: List<String>, val pinned: List<String>)

    fun deletePlan(calls: List<CallRecord>, selected: Collection<String>): DeletePlan {
        val chosen = calls.filter { it.id in selected && !it.inProgress }
        val (pinned, unpinned) = chosen.partition { it.pinned }
        return DeletePlan(unpinned.map { it.id }, pinned.map { it.id })
    }

    fun formatLabel(call: CallRecord): String? {
        if (call.inProgress || call.audioDeleted) return null
        val ext = call.audioFile.substringAfterLast('.', "").lowercase()
        return when (call.codec ?: ext) {
            "opus", "ogg", "oga" -> "Opus"
            "aac", "m4a", "mp4" -> "AAC"
            "mp3" -> "MP3"
            "" -> null
            else -> ext.uppercase().takeIf { it.isNotEmpty() && it.length <= 5 }
        }
    }

    fun hasOwnNote(call: CallRecord): Boolean = call.headlineEdited && !call.headline.isNullOrBlank()

    fun validFilter(filter: String?, categories: List<Folder>): String? =
        filter?.takeIf { id -> BuiltInFilter.of(id) != null || categories.any { it.id == id } }

    fun warning(
        disclaimer: Boolean,
        access: AccessStatus,
        phone: Boolean,
        notifications: Boolean,
        packInstalled: Boolean,
        transcribe: Boolean,
        way: AccessWay = AccessWay.SHIZUKU,
    ): HomeWarning? = when {
        !disclaimer -> HomeWarning.SETUP
        access == AccessStatus.NOT_PAIRED -> HomeWarning.BUILT_IN_UNPAIRED
        access == AccessStatus.NOT_RUNNING && way == AccessWay.BUILT_IN -> HomeWarning.BUILT_IN_STOPPED
        access == AccessStatus.NOT_INSTALLED -> HomeWarning.SHIZUKU_MISSING
        access == AccessStatus.NOT_RUNNING -> HomeWarning.SHIZUKU_STOPPED
        access != AccessStatus.READY -> HomeWarning.SHIZUKU
        !phone || !notifications -> HomeWarning.PERMISSION
        transcribe && !packInstalled -> HomeWarning.SPEECH
        else -> null
    }

    fun binBadge(count: Int, locale: Locale = Locale.getDefault()): String? = when {
        count <= 0 -> null
        count > 99 -> String.format(locale, "%d+", 99)
        else -> String.format(locale, "%d", count)
    }
}
