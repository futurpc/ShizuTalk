package app.shizutalk.data

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object ShareCache {
    const val FULL = "full"
    const val M4A_MIX = "m4a-mix"
    const val M4A_SIDES = "m4a-sides"
    private const val KEEP_MS = 7 * 24 * 60 * 60 * 1000L
    private const val MAX_BYTES = 300L * 1024 * 1024
    private const val KEY = ".key"
    private const val PART = ".part"
    private val slots = ConcurrentHashMap<String, Slot>()
    private val held = ConcurrentHashMap<String, Int>()

    private class Slot {
        val build = Any()
        var generation = 0L
        @Volatile var writing = false
    }

    data class Entry(val id: String, val usedAt: Long, val bytes: Long)

    fun key(call: CallRecord, sourceBytes: Long, variant: String, name: String, quality: Int?): String =
        listOf(call.id, call.audioFile, call.channels, call.durationMs, sourceBytes, variant, quality ?: "-", name).joinToString("|")

    fun fresh(storedKey: String?, key: String, fileBytes: Long): Boolean = storedKey == key && fileBytes > 0

    fun stale(entries: List<Entry>, now: Long, keepMs: Long = KEEP_MS, maxBytes: Long = MAX_BYTES, keep: Set<String> = emptySet()): List<String> {
        val old = entries.filter { it.id !in keep && it.usedAt < now - keepMs }.map { it.id }.toSet()
        var total = entries.filter { it.id !in old }.sumOf { it.bytes }
        val over = mutableListOf<String>()
        for (e in entries.filter { it.id !in old && it.id !in keep }.sortedBy { it.usedAt }) {
            if (total <= maxBytes) break
            over += e.id
            total -= e.bytes
        }
        return old.toList() + over
    }

    fun get(context: Context, call: CallRecord, variant: String, fileName: String, key: String, make: (File) -> Boolean): File? =
        get(root(context), call.id, variant, fileName, key, make = make)

    internal fun get(root: File, id: String, variant: String, fileName: String, key: String, maxBytes: Long = MAX_BYTES, make: (File) -> Boolean): File? {
        val slot = slot(id)
        val file = synchronized(slot.build) { build(root, id, slot, variant, fileName, key, make) }
        if (file != null) prune(root, held.keys + id, maxBytes)
        return file
    }

    fun <T> holding(ids: Collection<String>, block: () -> T): T {
        val own = ids.toSet()
        own.forEach { held.merge(it, 1, Int::plus) }
        try {
            return block()
        } finally {
            own.forEach { id -> held.computeIfPresent(id) { _, n -> (n - 1).takeIf { it > 0 } } }
        }
    }

    fun remove(context: Context, id: String) = remove(root(context), id)

    internal fun remove(root: File, id: String) {
        val slot = slot(id)
        synchronized(slot) {
            slot.generation++
            if (!slot.writing) File(root, id).deleteRecursively()
        }
    }

    private fun build(root: File, id: String, slot: Slot, variant: String, fileName: String, key: String, make: (File) -> Boolean): File? {
        val dir = File(root, "$id/$variant")
        val keyFile = File(dir.parentFile, "$variant$KEY")
        val target = File(dir, fileName)
        val part = File(dir, PART)
        val generation = synchronized(slot) {
            val stored = runCatching { keyFile.takeIf { it.isFile }?.readText() }.getOrNull()
            if (fresh(stored, key, if (target.isFile) target.length() else 0L)) {
                keyFile.setLastModified(System.currentTimeMillis())
                return target
            }
            keyFile.delete()
            dir.deleteRecursively()
            dir.mkdirs()
            slot.writing = true
            slot.generation
        }
        val made = runCatching { make(part) && part.length() > 0 }.getOrDefault(false)
        synchronized(slot) {
            slot.writing = false
            val current = slot.generation == generation
            if (made && current && part.renameTo(target) && runCatching { keyFile.writeText(key) }.isSuccess) return target
            if (!current) {
                File(root, id).deleteRecursively()
            } else {
                keyFile.delete()
                dir.deleteRecursively()
                dir.parentFile?.delete()
            }
            return null
        }
    }

    private fun prune(root: File, keep: Set<String>, maxBytes: Long) {
        val entries = root.listFiles()?.filter { it.isDirectory }.orEmpty().map { d ->
            val files = d.walkBottomUp().filter { it.isFile }.toList()
            Entry(d.name, files.filter { it.name.endsWith(KEY) }.maxOfOrNull { it.lastModified() } ?: d.lastModified(), files.sumOf { it.length() })
        }
        val busy = slots.filterValues { it.writing }.keys
        stale(entries, System.currentTimeMillis(), maxBytes = maxBytes, keep = busy + keep).forEach { id ->
            val slot = slot(id)
            synchronized(slot) { if (!slot.writing) File(root, id).deleteRecursively() }
        }
    }

    private fun slot(id: String): Slot = slots.computeIfAbsent(id) { Slot() }

    private fun root(context: Context): File = File(context.cacheDir, "shares").apply { mkdirs() }
}
