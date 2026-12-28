package app.shizutalk.search

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import java.text.Normalizer
import java.util.Locale

class Normalized(val text: String, val origin: IntArray)

object TextNorm {
    private val finals = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')
    private val dropped = setOf('\'', '"', '`', '׳', '״', '‘', '’', '“', '”', '´')

    fun normalize(source: String): Normalized {
        val out = StringBuilder(source.length)
        var origin = IntArray(source.length + 4)
        var n = 0
        walk(source) { ch, i ->
            if (n == origin.size) origin = origin.copyOf(origin.size * 2)
            out.append(ch)
            origin[n++] = i
        }
        while (out.isNotEmpty() && out.last() == ' ') {
            out.setLength(out.length - 1)
            n--
        }
        return Normalized(out.toString(), origin.copyOf(n))
    }

    fun normalizeText(source: String): String {
        val out = StringBuilder(source.length)
        walk(source) { ch, _ -> out.append(ch) }
        while (out.isNotEmpty() && out.last() == ' ') out.setLength(out.length - 1)
        return out.toString()
    }

    private inline fun walk(source: String, emit: (Char, Int) -> Unit) {
        var lastSpace = true
        for (i in source.indices) {
            val c = source[i]
            if (c in '\u0591'..'\u05C7' && c != '\u05BE') continue
            if (c in dropped) continue
            val mapped = finals[c] ?: c
            if (mapped.code < 0x80 || mapped in '\u0590'..'\u05FF') {
                val f = if (mapped.code < 0x80) mapped.lowercaseChar() else mapped
                if (f.isLetterOrDigit()) {
                    emit(f, i)
                    lastSpace = false
                } else if (!lastSpace) {
                    emit(' ', i)
                    lastSpace = true
                }
                continue
            }
            for (f in fold(mapped)) {
                if (f.isLetterOrDigit()) {
                    emit(f, i)
                    lastSpace = false
                } else if (!lastSpace) {
                    emit(' ', i)
                    lastSpace = true
                }
            }
        }
    }

    private fun fold(c: Char): String {
        if (c.code < 0x80) return c.lowercaseChar().toString()
        if (c in '֐'..'׿') return c.toString()
        val decomposed = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
        return decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase(Locale.ROOT)
    }

    fun digits(source: String): String = source.filter { it.isDigit() }

    fun terms(query: String): List<String> = normalize(query).text.split(' ').filter { it.isNotEmpty() }.distinct()
}

enum class FieldKind { TITLE, NUMBER, DESCRIPTION, SUMMARY, CATEGORY, TRANSCRIPT, APP }

class Field(
    val kind: FieldKind,
    val original: String,
    val startMs: Long = -1,
    val speaker: Speaker? = null,
) {
    val norm: String = if (kind == FieldKind.NUMBER) TextNorm.digits(original) else TextNorm.normalizeText(original)

    val size: Int get() = original.length + norm.length

    private fun located(): Normalized = if (kind == FieldKind.NUMBER) digitsOnly(original) else TextNorm.normalize(original)

    private fun digitsOnly(s: String): Normalized {
        var origin = IntArray(s.length)
        val out = StringBuilder()
        var n = 0
        s.forEachIndexed { i, c -> if (c.isDigit()) { out.append(c); origin[n++] = i } }
        return Normalized(out.toString(), origin.copyOf(n))
    }

    fun ranges(terms: List<String>): List<IntRange> {
        val norm = located()
        val found = mutableListOf<IntRange>()
        for (term in terms) {
            val needle = if (kind == FieldKind.NUMBER) TextNorm.digits(term) else term
            if (needle.isEmpty()) continue
            var from = 0
            while (true) {
                val at = norm.text.indexOf(needle, from)
                if (at < 0) break
                val end = at + needle.length - 1
                found.add(norm.origin[at]..norm.origin[end])
                from = at + needle.length
            }
        }
        return merge(found)
    }

    fun matches(term: String): Boolean = if (kind == FieldKind.NUMBER) {
        val d = TextNorm.digits(term)
        d.length >= 3 && d.length == term.length && norm.contains(d)
    } else {
        norm.contains(term)
    }

    private fun merge(list: List<IntRange>): List<IntRange> {
        if (list.isEmpty()) return list
        val sorted = list.sortedBy { it.first }
        val out = mutableListOf(sorted.first())
        for (r in sorted.drop(1)) {
            val last = out.last()
            if (r.first <= last.last + 1) out[out.size - 1] = last.first..maxOf(last.last, r.last) else out.add(r)
        }
        return out
    }
}

class CallDoc(
    val callId: String,
    private val meta: List<Field>,
    private val transcript: List<Field>?,
    private val loader: (() -> List<Field>)? = null,
) {
    constructor(callId: String, fields: List<Field>) : this(callId, fields, emptyList())

    val held: Int = meta.sumOf { it.size } + (transcript?.sumOf { it.size } ?: 0)

    val fields: List<Field>
        get() {
            val lines = transcript ?: loader?.invoke() ?: return meta
            return if (lines.isEmpty()) meta else meta + lines
        }

    companion object {
        fun metaFields(call: CallRecord, categoryName: String?): List<Field> {
            val fields = mutableListOf<Field>()
            fields.add(Field(FieldKind.TITLE, call.title))
            call.name?.takeIf { it.isNotBlank() && it != call.title }?.let { fields.add(Field(FieldKind.TITLE, it)) }
            call.number?.takeIf { it.isNotBlank() }?.let {
                fields.add(Field(FieldKind.NUMBER, it))
                if (it != call.title) fields.add(Field(FieldKind.TITLE, it))
            }
            call.headline?.takeIf { it.isNotBlank() }?.let { fields.add(Field(FieldKind.DESCRIPTION, it)) }
            call.summary?.takeIf { it.isNotBlank() }?.let { fields.add(Field(FieldKind.SUMMARY, it)) }
            categoryName?.takeIf { it.isNotBlank() }?.let { fields.add(Field(FieldKind.CATEGORY, it)) }
            call.appName?.takeIf { it.isNotBlank() }?.let { fields.add(Field(FieldKind.APP, it)) }
            return fields
        }

        fun transcriptFields(transcript: Transcript?): List<Field> =
            transcript?.segments?.filter { it.text.isNotBlank() }?.map { Field(FieldKind.TRANSCRIPT, it.text, it.startMs, it.speaker) }.orEmpty()

        fun of(call: CallRecord, transcript: Transcript?, categoryName: String?): CallDoc =
            CallDoc(call.id, metaFields(call, categoryName), transcriptFields(transcript))
    }
}

data class SearchFilters(
    val contact: String? = null,
    val minMs: Long? = null,
    val maxMs: Long? = null,
    val fromMs: Long? = null,
    val toMs: Long? = null,
    val category: String? = null,
    val direction: Direction? = null,
    val people: Set<String>? = null,
    val apps: Set<String>? = null,
) {
    val active: Boolean get() = contact != null || minMs != null || maxMs != null || fromMs != null || toMs != null || category != null || direction != null || people != null || apps != null

    fun accepts(call: CallRecord): Boolean {
        if (contact != null && contactKey(call) != contact) return false
        if (minMs != null && call.durationMs < minMs) return false
        if (maxMs != null && call.durationMs > maxMs) return false
        if (fromMs != null && call.startedAt < fromMs) return false
        if (toMs != null && call.startedAt > toMs) return false
        if (category != null && call.folderId != category) return false
        if (direction != null && call.direction != direction) return false
        if (people != null && contactKey(call) !in people) return false
        if (apps != null && call.appPackage !in apps) return false
        return true
    }

    companion object {
        fun contactKey(call: CallRecord): String =
            call.number?.let { TextNorm.digits(it) }?.takeIf { it.isNotEmpty() } ?: call.title
    }
}

data class Hit(
    val callId: String,
    val kind: FieldKind?,
    val text: String,
    val ranges: List<IntRange>,
    val startMs: Long = -1,
    val speaker: Speaker? = null,
)

object CallSearch {
    private val snippetOrder = listOf(FieldKind.TRANSCRIPT, FieldKind.SUMMARY, FieldKind.DESCRIPTION, FieldKind.CATEGORY, FieldKind.APP, FieldKind.TITLE, FieldKind.NUMBER)

    fun matches(doc: CallDoc, terms: List<String>): Boolean {
        val fields = doc.fields
        return terms.all { term -> fields.any { it.matches(term) } }
    }

    fun hit(doc: CallDoc, terms: List<String>): Hit {
        if (terms.isEmpty()) return Hit(doc.callId, null, "", emptyList())
        val fields = doc.fields
        val best = snippetOrder.firstNotNullOfOrNull { kind ->
            fields.filter { it.kind == kind }
                .map { f -> f to terms.count { f.matches(it) } }
                .filter { it.second > 0 }
                .maxByOrNull { it.second }
                ?.first
        } ?: return Hit(doc.callId, null, "", emptyList())
        return snippet(doc.callId, best, best.ranges(terms))
    }

    fun search(docs: List<CallDoc>, query: String): List<Hit> {
        val terms = TextNorm.terms(query)
        return docs.filter { matches(it, terms) }.map { hit(it, terms) }
    }

    private const val BEFORE = 40
    private const val AFTER = 110

    fun snippet(callId: String, field: Field, ranges: List<IntRange>): Hit {
        val text = field.original
        val first = ranges.firstOrNull()?.first ?: 0
        if (text.length <= BEFORE + AFTER || first < BEFORE) {
            val end = minOf(text.length, BEFORE + AFTER)
            val cut = if (end < text.length) wordEnd(text, end) else text.length
            val body = text.substring(0, cut) + if (cut < text.length) "…" else ""
            return Hit(callId, field.kind, body, ranges.filter { it.last < cut }, field.startMs, field.speaker)
        }
        val start = wordStart(text, first - BEFORE)
        val end = minOf(text.length, first + AFTER)
        val cut = if (end < text.length) wordEnd(text, end) else text.length
        val body = "…" + text.substring(start, cut) + if (cut < text.length) "…" else ""
        val shifted = ranges.filter { it.first >= start && it.last < cut }.map { (it.first - start + 1)..(it.last - start + 1) }
        return Hit(callId, field.kind, body, shifted, field.startMs, field.speaker)
    }

    private fun wordStart(text: String, at: Int): Int {
        var i = at.coerceIn(0, text.length)
        while (i > 0 && !text[i - 1].isWhitespace()) i--
        return i
    }

    private fun wordEnd(text: String, at: Int): Int {
        var i = at.coerceIn(0, text.length)
        while (i < text.length && !text[i].isWhitespace()) i++
        return i
    }
}
