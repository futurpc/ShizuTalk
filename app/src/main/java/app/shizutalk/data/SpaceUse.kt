package app.shizutalk.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Process
import android.os.storage.StorageManager
import java.io.File
import java.nio.file.Files

enum class SpaceKind { CALLS, SEARCH, TRANSCRIPTS, SUMMARIES, BIN, OTHER }

class SpaceUse(sizes: Map<SpaceKind, Long>) {
    val parts: List<Pair<SpaceKind, Long>> =
        SpaceKind.entries.map { it to (sizes[it] ?: 0L).coerceAtLeast(0L) }.filter { (kind, bytes) -> bytes > 0 || kind == SpaceKind.CALLS }
    val total: Long = parts.sumOf { it.second }

    fun shares(smallest: Float = 0.012f): List<Pair<SpaceKind, Float>> =
        if (total <= 0) emptyList()
        else parts.filter { it.second > 0 }.map { (kind, bytes) -> kind to (bytes.toFloat() / total).coerceAtLeast(smallest) }

    companion object {
        fun measure(context: Context, calls: List<CallRecord>, bin: List<CallRecord>, proceed: () -> Unit = {}): SpaceUse {
            val files = context.filesDir
            val search = sizeOf(File(files, "search-model")) + sizeOf(File(files, "search-index"))
            val transcripts = sizeOf(File(files, "speech"))
            val summaries = sizeOf(File(files, "summary"))
            proceed()
            val texts = (calls + bin).associate { it.id to CallStore.textBytes(it.id) }
            fun audio(list: List<CallRecord>) = list.sumOf {
                proceed()
                runCatching { Recordings.size(context, it) }.getOrDefault(0L)
            }
            fun text(list: List<CallRecord>) = list.sumOf { texts[it.id] ?: 0L }
            val inApp = (calls + bin).sumOf { if (it.audioUri == null) CallStore.audio(it).length() else 0L } + texts.values.sum()
            val other = sizeOf(context.dataDir) - search - transcripts - summaries - inApp
            return SpaceUse(
                mapOf(
                    SpaceKind.CALLS to audio(calls) + text(calls),
                    SpaceKind.SEARCH to search,
                    SpaceKind.TRANSCRIPTS to transcripts,
                    SpaceKind.SUMMARIES to summaries,
                    SpaceKind.BIN to audio(bin) + text(bin),
                    SpaceKind.OTHER to other.coerceAtLeast(0L) + appBytes(context),
                ),
            )
        }

        fun sizeOf(root: File): Long =
            root.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }.filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }.sumOf { it.length() }

        private fun appBytes(context: Context): Long = runCatching {
            context.getSystemService(StorageStatsManager::class.java)
                .queryStatsForPackage(StorageManager.UUID_DEFAULT, context.packageName, Process.myUserHandle()).appBytes
        }.getOrElse { File(context.applicationInfo.sourceDir).length() }
    }
}
