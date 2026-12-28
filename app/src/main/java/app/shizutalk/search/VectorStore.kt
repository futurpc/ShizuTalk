package app.shizutalk.search

import java.io.File

class VectorStore(root: File, version: String, private val dimensions: Int, private val budget: Long = 24_000_000L) {
    private val dir = File(root, version)
    private val lock = Any()
    private var stamps: HashMap<String, IndexStamp>? = null
    private val held = HashMap<String, CallVectors>()
    private var heldBytes = 0L

    init {
        root.listFiles()?.filter { it.name != version }?.forEach { it.deleteRecursively() }
    }

    private fun file(id: String) = File(dir, "$id.vec")

    private fun stamps(): HashMap<String, IndexStamp> = stamps ?: HashMap<String, IndexStamp>().also { map ->
        dir.listFiles().orEmpty().forEach { f ->
            val id = f.name.removeSuffix(".vec")
            val stamp = if (id == f.name) null else runCatching { f.inputStream().buffered(64).use { VectorFile.stamp(it, dimensions) } }.getOrNull()
            if (stamp == null) f.delete() else map[id] = stamp
        }
        stamps = map
    }

    fun ids(): Set<String> = synchronized(lock) { stamps().keys.toSet() }

    fun stamp(id: String): IndexStamp? = synchronized(lock) { stamps()[id] }

    fun read(id: String): CallVectors? = synchronized(lock) {
        if (id !in stamps()) return null
        held[id]?.let { return it }
        val vectors = runCatching { file(id).inputStream().buffered().use { VectorFile.vectors(it, dimensions) } }.getOrNull()
        if (vectors == null) {
            remove(id)
        } else if (heldBytes + vectors.data.size <= budget) {
            held[id] = vectors
            heldBytes += vectors.data.size
        }
        vectors
    }

    fun write(id: String, stamp: IndexStamp, vectors: CallVectors, allowed: () -> Boolean): Boolean = synchronized(lock) {
        if (!allowed()) return false
        dir.mkdirs()
        val tmp = File(dir, "$id.tmp")
        val saved = runCatching { tmp.outputStream().buffered().use { VectorFile.write(it, stamp, vectors) } }.isSuccess && tmp.renameTo(file(id))
        if (!saved) {
            tmp.delete()
            return false
        }
        stamps()[id] = stamp
        drop(id)
        true
    }

    fun remove(id: String) = synchronized(lock) {
        stamps?.remove(id)
        drop(id)
        file(id).delete()
        File(dir, "$id.tmp").delete()
        Unit
    }

    fun clear() = synchronized(lock) {
        forget()
        stamps = null
        dir.deleteRecursively()
        Unit
    }

    fun forget() = synchronized(lock) {
        held.clear()
        heldBytes = 0
    }

    fun bytes(): Long = dir.listFiles().orEmpty().sumOf { it.length() }

    private fun drop(id: String) {
        held.remove(id)?.let { heldBytes -= it.data.size }
    }
}
