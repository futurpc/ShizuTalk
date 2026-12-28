package app.shizutalk.search

class SettingDoc(
    val id: Int,
    val title: String,
    val summary: String? = null,
    val page: String = "",
    val section: String? = null,
    val keywords: List<String> = emptyList(),
)

object SettingsMatch {
    private const val TITLE = 4f
    private const val KEYWORD = 2f
    private const val PLACE = 1.5f
    private const val SUMMARY = 1f

    private const val HEBREW_PREFIXES = "והבלמשכ"
    private const val STEM_ENDINGS = "התهت"
    private val arabicPrefixes = listOf("وال", "بال", "كال", "فال", "ال", "لل", "و", "ب", "ل", "ف", "ك")

    private class Prepared(val doc: SettingDoc, val fields: List<Pair<Float, List<String>>>)

    fun search(docs: List<SettingDoc>, query: String): List<SettingDoc> {
        val terms = words(query).distinct()
        if (terms.isEmpty()) return emptyList()
        val whole = normalize(query)
        val prepared = docs.map(::prepare)
        val fuzzy = terms.associateWith { term -> prepared.none { doc -> doc.fields.any { (_, list) -> list.any { quality(term, it, fuzzy = false) > 0f } } } }
        return prepared.mapIndexedNotNull { index, doc ->
            score(doc, terms, fuzzy, whole)?.let { Triple(doc.doc, it, index) }
        }
            .sortedWith(compareByDescending<Triple<SettingDoc, Float, Int>> { it.second }.thenBy { it.third })
            .map { it.first }
    }

    private fun prepare(doc: SettingDoc): Prepared = Prepared(
        doc,
        listOfNotNull(
            TITLE to words(doc.title),
            KEYWORD to doc.keywords.flatMap(::words),
            PLACE to words(doc.page) + doc.section?.let(::words).orEmpty(),
            doc.summary?.let { SUMMARY to words(it) },
        ).map { (weight, list) -> weight to (list + list.zipWithNext { a, b -> a + b }) },
    )

    private fun score(doc: Prepared, terms: List<String>, fuzzy: Map<String, Boolean>, whole: String): Float? {
        var total = 0f
        for (term in terms) {
            var best = 0f
            for ((weight, list) in doc.fields) {
                for (word in list) {
                    val q = quality(term, word, fuzzy.getValue(term))
                    if (q > 0f && weight * q > best) best = weight * q
                }
            }
            if (best == 0f) return null
            total += best
        }
        val title = words(doc.doc.title)
        total += when {
            normalize(doc.doc.title).startsWith(whole) -> TITLE
            title.isNotEmpty() && quality(terms[0], title[0], fuzzy.getValue(terms[0])) > 0f -> TITLE / 2
            else -> 0f
        }
        return total - 0.05f * title.size
    }

    fun normalize(text: String): String {
        val folded = TextNorm.normalizeText(text)
        if (folded.none { it == 'ة' || it == 'ى' || it == 'ß' || it == 'ı' }) return folded
        return buildString(folded.length) {
            for (c in folded) {
                when (c) {
                    'ة' -> append('ه')
                    'ى' -> append('ي')
                    'ß' -> append("ss")
                    'ı' -> append('i')
                    else -> append(c)
                }
            }
        }
    }

    fun words(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() }

    fun quality(term: String, word: String, fuzzy: Boolean = true): Float {
        if (term.isEmpty() || word.isEmpty()) return 0f
        if (word == term) return 1f
        if (word.startsWith(term)) return 0.9f
        if (term.any(::isCjk) && word.contains(term)) return 0.85f
        val wordForms = forms(word, 2)
        for (t in forms(term, 3)) for (w in wordForms) {
            if (w.startsWith(t)) return 0.75f
        }
        if (!fuzzy || term.length < 4 || term.any(::isCjk)) return 0f
        if (term[0] != word[0] && term.length < 6) return 0f
        val allowed = if (term.length >= 8) 2 else 1
        val d = prefixDistance(term, word, allowed)
        return if (d <= allowed) 0.7f - 0.15f * d else 0f
    }

    private fun forms(word: String, rest: Int): List<String> {
        val out = mutableListOf(word)
        if (word[0] in HEBREW_PREFIXES && word.length - 1 >= rest) {
            out += word.substring(1)
            if (word[1] in HEBREW_PREFIXES && word.length - 2 >= rest) out += word.substring(2)
        }
        for (p in arabicPrefixes) {
            if (word.length - p.length >= rest && word.startsWith(p)) out += word.substring(p.length)
        }
        for (f in out.toList()) {
            if (f.length >= 4 && f.last() in STEM_ENDINGS) out += f.dropLast(1)
        }
        return out
    }

    private fun isCjk(c: Char): Boolean =
        c in '぀'..'ヿ' || c in '㐀'..'䶿' || c in '一'..'鿿' || c in '豈'..'﫿' || c in '가'..'힯'

    fun prefixDistance(term: String, word: String, allowed: Int): Int {
        val n = term.length
        val m = minOf(word.length, n + allowed)
        if (m < n - allowed) return allowed + 1
        val rows = Array(n + 1) { IntArray(m + 1) }
        for (j in 0..m) rows[0][j] = j
        for (i in 1..n) {
            rows[i][0] = i
            for (j in 1..m) {
                val cost = if (term[i - 1] == word[j - 1]) 0 else 1
                var v = minOf(rows[i - 1][j] + 1, rows[i][j - 1] + 1, rows[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && term[i - 1] == word[j - 2] && term[i - 2] == word[j - 1]) v = minOf(v, rows[i - 2][j - 2] + 1)
                rows[i][j] = v
            }
        }
        var best = allowed + 1
        for (j in maxOf(0, n - allowed)..m) best = minOf(best, rows[n][j])
        return best
    }
}
