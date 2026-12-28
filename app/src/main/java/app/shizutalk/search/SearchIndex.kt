package app.shizutalk.search

import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Folder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SearchIndex {
    const val BUDGET_CHARS = 4_000_000L

    private class Entry(val call: CallRecord, val stamp: Long, val category: String?, val doc: CallDoc)

    private val cache = HashMap<String, Entry>()
    private var held = 0L

    suspend fun docs(calls: List<CallRecord>, folders: List<Folder>): List<CallDoc> = withContext(Dispatchers.IO) {
        val names = folders.associate { it.id to it.name }
        val ids = calls.map { it.id }.toSet()
        synchronized(cache) { cache.keys.filter { it !in ids }.forEach { drop(it) } }
        calls.map { call ->
            val stamp = CallStore.transcriptModified(call.id)
            val category = call.folderId?.let(names::get)
            val cached = synchronized(cache) { cache[call.id] }
            if (cached != null && cached.call == call && cached.stamp == stamp && cached.category == category) {
                cached.doc
            } else {
                build(call, stamp, category)
            }
        }
    }

    private fun build(call: CallRecord, stamp: Long, category: String?): CallDoc {
        val meta = CallDoc.metaFields(call, category)
        val lines = if (stamp > 0) CallDoc.transcriptFields(CallStore.transcript(call.id)) else emptyList()
        val size = lines.sumOf { it.size }.toLong()
        val doc = synchronized(cache) {
            drop(call.id)
            if (held + size <= BUDGET_CHARS) {
                CallDoc(call.id, meta, lines)
            } else {
                val id = call.id
                CallDoc(id, meta, null) { if (stamp > 0) CallDoc.transcriptFields(CallStore.transcript(id)) else emptyList() }
            }.also {
                cache[call.id] = Entry(call, stamp, category, it)
                held += it.held
            }
        }
        return doc
    }

    private fun drop(id: String) {
        cache.remove(id)?.let { held -= it.doc.held }
    }
}
