package app.shizutalk.debug

import android.content.Context
import android.content.Intent
import android.os.Debug
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Direction
import app.shizutalk.data.JobState
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import app.shizutalk.data.TranscriptEdits
import app.shizutalk.search.AiSearch
import app.shizutalk.search.Embedder
import app.shizutalk.search.NearRank
import app.shizutalk.search.Pieces
import app.shizutalk.search.SearchModel
import app.shizutalk.summary.LocalModel
import app.shizutalk.work.CallService
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object DebugAiSearch {
    private const val PREFIX = "ai-"

    suspend fun handle(context: Context, intent: Intent): String {
        val id = intent.getStringExtra("id")?.let { if (CallStore.get(it) != null) it else PREFIX + it }
        val model = LocalModel.file(context, SearchModel)
        return when (intent.getStringExtra("do")) {
            "import" -> import(File(context.filesDir, "import/" + (intent.getStringExtra("file") ?: "calls.json")), intent.getIntExtra("count", 1000))
            "long" -> long(intent.getIntExtra("lines", 700))
            "eval" -> eval(context, File(context.filesDir, "import/" + (intent.getStringExtra("file") ?: "queries.json")))
            "vectors" -> {
                val out = File(context.filesDir, "debug").apply { mkdirs() }.resolve("vectors.txt")
                val texts = JSONArray(File(context.filesDir, "import/texts.json").readText())
                out.bufferedWriter().use { w ->
                    for (i in 0 until texts.length()) {
                        var v = Embedder.query(model, texts.getString(i))
                        while (v == null) v = Embedder.query(model, texts.getString(i))
                        w.appendLine(v.joinToString(" "))
                    }
                }
                "${texts.length()} vectors"
            }
            "ready" -> { AiSearch.modelReady(); "installed=${AiSearch.installed.value}" }
            "download" -> { CallService.downloadModel(context, SearchModel); "queued" }
            "remove" -> { AiSearch.remove(); "removing" }
            "bench" -> bench(context, model)
            "rename" -> { CallStore.rename(id!!, intent.getStringExtra("name")); "renamed $id" }
            "edit" -> {
                val t = CallStore.transcript(id!!)!!
                val at = intent.getIntExtra("line", 0)
                CallStore.saveTranscript(id, TranscriptEdits.replace(t, at, intent.getStringExtra("text")!!, t.segments[at].speaker, System.currentTimeMillis()))
                "edited $id"
            }
            "trash" -> { CallStore.trash(listOf(id!!)); "trashed" }
            "restore" -> { CallStore.restore(listOf(id!!)); "restored" }
            "erase" -> { CallStore.delete(id!!); "erased" }
            "wipe" -> { (CallStore.calls.value + CallStore.bin.value).filter { it.id.startsWith(PREFIX) }.forEach { CallStore.delete(it.id) }; "wiped" }
            "heavy" -> {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { app.shizutalk.work.ModelTurn.take { kotlinx.coroutines.delay(intent.getLongExtra("ms", 20_000)) } }
                "busy"
            }
            "scores" -> scores(context, model)
            "ask" -> ask(intent.getStringExtra("q")!!)
            else -> status(id)
        }
    }

    private fun status(id: String?): String {
        val store = AiSearch.index
        val files = store.ids()
        val one = id?.let { " $it stamp=${store.stamp(it)} pieces=${store.read(it)?.size}" }.orEmpty()
        return "installed=${AiSearch.installed.value} progress=${AiSearch.progress.value} indexed=${files.size} bytes=${store.bytes()} open=${Embedder.open} ${memory()}$one"
    }

    private fun memory(): String {
        val lines = File("/proc/self/status").readLines().filter { it.startsWith("VmHWM") || it.startsWith("VmRSS") || it.startsWith("RssAnon") }
        return lines.joinToString(" ") { it.replace(Regex("\\s+"), "") } + " pss=${Debug.getPss()}kB"
    }

    private suspend fun ask(q: String): String {
        val started = System.nanoTime()
        val terms = app.shizutalk.search.TextNorm.terms(q)
        val matches = app.shizutalk.search.SearchIndex.docs(CallStore.calls.value, emptyList()).filter { app.shizutalk.search.CallSearch.matches(it, terms) }
            .map { app.shizutalk.search.CallSearch.hit(it, terms) }.associateBy { it.callId }
        val answer = AiSearch.closest(q, CallStore.calls.value, matches)
        val took = (System.nanoTime() - started) / 1_000_000
        return "took=${took}ms\n" + when (answer) {
            is app.shizutalk.search.Answer.Found -> answer.hits.joinToString("\n") { "${it.callId} @${it.startMs} ${it.text.take(60).replace('\n', '/')}" }
            is app.shizutalk.search.Answer.Refused -> "off ${answer.why}"
        }
    }

    private suspend fun scores(context: Context, model: File): String {
        val queries = JSONArray(File(context.filesDir, "import/queries.json").readText())
        val store = AiSearch.index
        val calls = CallStore.calls.value
        val texts = calls.associate { c -> c.id to Pieces.of(CallStore.transcript(c.id)?.segments.orEmpty(), Pieces.titleOf(c)).associate { it.hash to it.text } }
        val out = File(context.filesDir, "debug").apply { mkdirs() }.resolve("scores.jsonl")
        out.bufferedWriter().use { w ->
            for (i in 0 until queries.length()) {
                val q = queries.getJSONObject(i)
                val vector = Embedder.query(model, q.getString("text")) ?: error("no vector")
                val terms = app.shizutalk.search.TextNorm.terms(q.getString("text"))
                val docs = app.shizutalk.search.SearchIndex.docs(calls, emptyList()).filter { app.shizutalk.search.CallSearch.matches(it, terms) }.map { it.callId }.toSet()
                val rows = JSONArray()
                calls.forEach { c ->
                    val v = store.read(c.id) ?: return@forEach
                    val near = NearRank.best(c.id, v, vector) ?: return@forEach
                    rows.put(JSONArray().put(c.id).put(near.score.toDouble()).put(texts[c.id]?.get(near.piece)?.length ?: -1).put(texts[c.id]?.values?.sumOf { it.length } ?: -1).put(c.id in docs))
                }
                w.appendLine(JSONObject().put("text", q.getString("text")).put("ok", q.getJSONArray("ok")).put("rows", rows).toString())
            }
        }
        return "scored ${queries.length()}"
    }

    private fun import(file: File, count: Int): String {
        val calls = JSONArray(file.readText())
        val now = System.currentTimeMillis()
        val n = minOf(count, calls.length())
        for (i in 0 until n) {
            val c = calls.getJSONObject(i)
            val lines = c.getJSONArray("segments")
            val segments = List(lines.length()) { k ->
                val s = lines.getJSONObject(k)
                Segment(k * 4000L, k * 4000L + 3500, runCatching { Speaker.valueOf(s.getString("speaker")) }.getOrDefault(Speaker.UNKNOWN), s.getString("text"))
            }
            save(PREFIX + c.getString("id"), text(c, "name"), text(c, "number"), now - (i + 1) * 5 * 3600_000L, c.optString("lang"), segments, i)
        }
        return "imported $n"
    }

    private fun text(o: JSONObject, key: String): String? = if (o.isNull(key)) null else o.getString(key).ifEmpty { null }

    private fun save(id: String, name: String?, number: String?, at: Long, language: String, segments: List<Segment>, i: Int) {
        val length = segments.size * 4000L
        CallStore.add(
            CallRecord(
                id = id, startedAt = at, endedAt = at + length, durationMs = length, number = number, name = name,
                direction = if (i % 2 == 0) Direction.INCOMING else Direction.OUTGOING, audioFile = "$id.ogg", transcript = JobState.DONE, audioDeleted = true,
            ),
            Transcript("test", language, segments, at),
        )
    }

    private fun long(lines: Int): String {
        val pool = CallStore.calls.value.filter { it.id.startsWith(PREFIX) }.mapNotNull { CallStore.transcript(it.id) }.flatMap { it.segments }
        val segments = List(lines) { k -> pool[k % pool.size].let { it.copy(startMs = k * 4000L, endMs = k * 4000L + 3500, text = it.text + " " + k) } }
        val id = PREFIX + "long-" + System.currentTimeMillis()
        save(id, "Long call", null, System.currentTimeMillis() - 60_000, "he", segments, 0)
        return "$id chars=${segments.sumOf { it.text.length }} pieces=${Pieces.of(segments, "Long call").size}"
    }

    private suspend fun eval(context: Context, file: File): String {
        val queries = JSONArray(file.readText())
        val calls = CallStore.calls.value.filter { it.id.startsWith(PREFIX) }
        val store = AiSearch.index
        val out = JSONArray()
        val hits = IntArray(3)
        var asked = 0
        val times = mutableListOf<Long>()
        for (i in 0 until queries.length()) {
            val q = queries.getJSONObject(i)
            val started = System.nanoTime()
            val vector = Embedder.query(LocalModel.file(context, SearchModel), q.getString("text")) ?: error("no vector")
            val order = NearRank.order(calls.mapNotNull { c -> store.read(c.id)?.let { NearRank.best(c.id, it, vector) } })
            times += (System.nanoTime() - started) / 1_000_000
            val top = order.take(10).map { it.callId.removePrefix(PREFIX) }
            out.put(JSONObject().put("text", q.getString("text")).put("top", JSONArray(top)).put("score", order.first().score.toDouble()))
            val ok = q.getJSONArray("ok").let { a -> List(a.length()) { a.getString(it) } }
            if (ok.isEmpty()) continue
            asked++
            listOf(1, 3, 5).forEachIndexed { k, n -> if (top.take(n).any { it in ok }) hits[k]++ }
        }
        File(context.filesDir, "debug").apply { mkdirs() }.resolve("eval.json").writeText(out.toString())
        times.sort()
        return "calls=${calls.size} asked=$asked top1/3/5=${hits.joinToString("/")} query ms median=${times[times.size / 2]} max=${times.last()}"
    }

    private suspend fun bench(context: Context, model: File): String {
        Embedder.release()
        val before = memory()
        val call = CallStore.calls.value.first { it.id.startsWith(PREFIX) && !it.id.contains("long") }
        val text = Pieces.of(CallStore.transcript(call.id)!!.segments, Pieces.titleOf(call)).first().input
        fun ms(from: Long) = (System.nanoTime() - from) / 1_000_000
        var at = System.nanoTime()
        Embedder.query(model, "invoice")
        val load = ms(at)
        val query = List(5) { at = System.nanoTime(); Embedder.query(model, "the invoice that bounced back $it"); ms(at) }
        val piece = List(5) { at = System.nanoTime(); Embedder.index(model, text) { true }; ms(at) }
        return "load+query=${load}ms query=$query piece(${text.length} chars, 2 threads)=$piece\nbefore $before\nafter ${memory()}"
    }
}
