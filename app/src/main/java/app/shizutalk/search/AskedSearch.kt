package app.shizutalk.search

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale

enum class AskedKind { TIME, CONTACT, DIRECTION, LENGTH, CATEGORY, APP }

class Known(calls: List<CallRecord>, folders: List<Folder>) {
    class Person(val words: List<String>, val key: String, val title: String, val saved: Boolean)

    val people: List<Person> = calls
        .flatMap { call ->
            val key = SearchFilters.contactKey(call)
            listOfNotNull(call.name?.let { Triple(it.trim(), key, true) }, call.customName?.let { Triple(it.trim(), key, false) })
        }
        .distinct()
        .map { (title, key, saved) -> Person(TextNorm.terms(title), key, title, saved) }
        .filter { person -> person.words.any { word -> word.any(Char::isLetter) } }
    val folders: List<Folder> = folders.filter { folder -> folder.name.count(Char::isLetter) >= 2 }.sortedByDescending { it.name.length }
    val apps: Map<String, String> = calls.mapNotNull { call -> call.appPackage?.let { id -> call.appName?.let { id to it } } }.toMap()
}

data class AskedSearch(
    val text: String,
    val filters: SearchFilters = SearchFilters(),
    val kinds: Set<AskedKind> = emptySet(),
    val labels: Map<AskedKind, String> = emptyMap(),
) {
    val everything: Boolean get() = kinds.isNotEmpty() && text.isEmpty()

    fun over(own: SearchFilters): SearchFilters = own.copy(
        people = filters.people,
        apps = filters.apps,
        minMs = own.minMs ?: filters.minMs,
        maxMs = own.maxMs ?: filters.maxMs,
        fromMs = own.fromMs ?: filters.fromMs,
        toMs = own.toMs ?: filters.toMs,
        category = own.category ?: filters.category,
        direction = own.direction ?: filters.direction,
    )

    companion object {
        fun setIn(own: SearchFilters): Set<AskedKind> = buildSet {
            if (own.fromMs != null || own.toMs != null) add(AskedKind.TIME)
            if (own.contact != null) add(AskedKind.CONTACT)
            if (own.direction != null) add(AskedKind.DIRECTION)
            if (own.minMs != null || own.maxMs != null) add(AskedKind.LENGTH)
            if (own.category != null) add(AskedKind.CATEGORY)
        }

        fun of(
            query: String,
            known: Known,
            skip: Set<AskedKind> = emptySet(),
            now: Long = System.currentTimeMillis(),
            zone: ZoneId = ZoneId.systemDefault(),
            weekStart: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek,
        ): AskedSearch {
            val time = AskedTime.of(query, now, zone, weekStart, open = false)
            var asked = AskedSearch(time.text)
            if (time.dated && AskedKind.TIME !in skip) {
                asked = asked.copy(filters = asked.filters.copy(fromMs = time.fromMs, toMs = time.toMs), kinds = setOf(AskedKind.TIME))
            }
            repeat(2) {
                for (reader in readers) {
                    if (reader.kind in skip || reader.kind in asked.kinds) continue
                    val next = reader.read(asked, known) ?: continue
                    asked = next.copy(text = squeeze(next.text), kinds = next.kinds + reader.kind)
                }
            }
            val text = AskedTime.clean(asked.text)
            return asked.copy(text = if (asked.kinds.isNotEmpty() && bare.matches(text)) "" else text)
        }

        private class Reader(val kind: AskedKind, val read: (AskedSearch, Known) -> AskedSearch?)

        private const val EN_CALL = "calls?|conversations?|recordings?"
        private const val HE_CALL = "ה?שיח(?:ה|ת|ות)|ה?הקלט(?:ה|ת|ות)"
        private const val HE_NOT = "(?:גבי|פני|אחר|א|ה|ו|י|כ|נו|כמ|מה|מי|זה|זאת)"

        private val spaces = Regex("\\s+")
        private fun squeeze(text: String) = text.replace(spaces, " ").trim()
        private fun words(pattern: String) = Regex("(?<![\\p{L}\\p{N}])(?:$pattern)(?![\\p{L}\\p{N}]|['’]\\p{L})", RegexOption.IGNORE_CASE)

        private val bare = Regex(
            "(?:(?:find|show|me|all|the|my|any|a|an|who|what|which|did|i|with|from|to|in|on|and|$EN_CALL|תמצא|תראה|לי|כל|את|מי|מה|עם|של|$HE_CALL)(?:\\s+|$))*",
            RegexOption.IGNORE_CASE,
        )

        private fun AskedSearch.without(match: MatchResult, kept: String = "") = copy(text = text.replaceRange(match.range, " $kept "))

        private val MINUTES = "(\\d{1,3}|half\\s+an?|an?|one|two|three|five|ten|fifteen|twenty|thirty)\\s*(minutes?|mins?|hours?)(?!\\s+ago)|(\\d{1,3})\\s+(דקות|שעות)|(חצי\\s+שעה|רבע\\s+שעה|שעה|שעתיים|דקה)"
        private val adjective = words("(long|short)(?=\\s+(?:(?:incoming|outgoing)\\s+)?(?:$EN_CALL)(?!\\p{L}))|($HE_CALL)\\s+ה?(ארוכה|ארוכות|קצרה|קצרות)")
        private val measured = words(
            "($EN_CALL)\\s+(?:(?:that\\s+(?:is|are|was|were)|of|lasting)\\s+)?(?:(longer\\s+than|over|above|more\\s+than|at\\s+least)|(?:shorter\\s+than|under|below|less\\s+than|up\\s+to))\\s+(?:$MINUTES)" +
                "|($HE_CALL)\\s+(?:של\\s+|שנמשכ(?:ה|ו)\\s+)?(?:(מעל|לפחות|(?:ה?ארוכ(?:ה|ות)\\s+)?(?:יותר\\s+)?(?:מ-?\\s*|מאשר\\s+)|ארוכ(?:ה|ות)\\s+מ-?\\s*)|(?:מתחת\\s+ל-?\\s*|עד|פחות\\s+מ-?\\s*|קצר(?:ה|ות)\\s+(?:יותר\\s+)?מ-?\\s*))\\s*(?:$MINUTES)",
        )

        private const val LONG_MS = 600_000L
        private const val SHORT_MS = 120_000L

        private val counts = mapOf("two" to 2L, "three" to 3L, "five" to 5L, "ten" to 10L, "fifteen" to 15L, "twenty" to 20L, "thirty" to 30L)

        private fun minutes(groups: List<String>): Long? {
            val (enCount, enUnit, heCount, heUnit, heWhole) = groups
            if (heWhole.isNotEmpty()) return when {
                heWhole.startsWith("חצי") -> 30
                heWhole.startsWith("רבע") -> 15
                heWhole == "שעה" -> 60
                heWhole == "שעתיים" -> 120
                else -> 1
            }
            if (heCount.isNotEmpty()) return heCount.toLong() * if (heUnit == "שעות") 60 else 1
            if (enCount.isEmpty()) return null
            val unit = if (enUnit.startsWith("h", ignoreCase = true)) 60L else 1L
            val word = enCount.lowercase(Locale.ROOT)
            return word.toLongOrNull()?.times(unit) ?: if (word.startsWith("half")) unit / 2 else unit * (counts[word] ?: 1L)
        }

        private fun length(asked: AskedSearch, known: Known): AskedSearch? {
            measured.find(asked.text)?.let { m ->
                val g = m.groupValues
                val english = g[1].isNotEmpty()
                val limit = minutes(if (english) g.subList(3, 8) else g.subList(10, 15))?.takeIf { it > 0 }?.times(60_000) ?: return@let
                val over = if (english) g[2].isNotEmpty() else g[9].isNotEmpty()
                val filters = if (over) asked.filters.copy(minMs = limit) else asked.filters.copy(maxMs = limit)
                return asked.without(m, if (english) g[1] else g[8]).copy(filters = filters)
            }
            val m = adjective.find(asked.text) ?: return null
            val long = m.groupValues[1].equals("long", ignoreCase = true) || m.groupValues[3].startsWith("ארוכ")
            return asked.without(m, m.groupValues[2]).copy(filters = if (long) asked.filters.copy(minMs = LONG_MS) else asked.filters.copy(maxMs = SHORT_MS))
        }

        private val sided = words("(incoming|outgoing)(?=\\s+(?:(?:long|short)\\s+)?(?:$EN_CALL)(?!\\p{L}))|($HE_CALL)\\s+(ה?ארוכה|ה?ארוכות|ה?קצרה|ה?קצרות)?\\s*ה?(נכנסת|נכנסות|יוצאת|יוצאות)")
        private val cameIn = words("(?:that\\s+|who\\s+)?(?:called|phoned|rang)\\s+(?:me|us)(?!\\s+(?:an?|names)\\s)|[שכ]{0,2}(?:התקשר|התקשרה|התקשרו|צלצל|צלצלה|צלצלו)\\s+(?:אליי|אלי|אלינו)")
        private val wentOut = words("(?:that\\s+)?(?:i|we)\\s+(?:called|phoned|rang)(?!\\s+(?:in|off|out|it|for|this|that)(?!\\p{L}))|[שכ]{0,2}(?:התקשרתי|התקשרנו|צלצלתי|צלצלנו)(?:\\s+אל)?")

        private fun direction(asked: AskedSearch, known: Known): AskedSearch? {
            sided.find(asked.text)?.let { m ->
                val g = m.groupValues
                val incoming = g[1].equals("incoming", ignoreCase = true) || g[4].startsWith("נכנס")
                return asked.without(m, "${g[2]} ${g[3]}").copy(filters = asked.filters.copy(direction = if (incoming) Direction.INCOMING else Direction.OUTGOING))
            }
            cameIn.find(asked.text)?.let { return asked.without(it).copy(filters = asked.filters.copy(direction = Direction.INCOMING)) }
            wentOut.find(asked.text)?.let { return asked.without(it).copy(filters = asked.filters.copy(direction = Direction.OUTGOING)) }
            return null
        }

        private fun category(asked: AskedSearch, known: Known): AskedSearch? {
            for (folder in known.folders) {
                val name = Regex.escape(folder.name.trim())
                val match = words("(?:(?:in|from)\\s+)?(?:the\\s+)?category\\s+$name|(?:in|from)\\s+(?:the\\s+)?$name\\s+category|[במ]?ה?קטגורי(?:ה|ית|יית)\\s+(?:של\\s+)?$name").find(asked.text)
                    ?: words("$name(?=\\s+(?:$EN_CALL)(?!\\p{L}))|(?<=(?:calls|conversations|recordings)\\s)(?:in|from)\\s+$name|(?<=(?:שיחות|שיחת|הקלטות)\\s)(?:של\\s+|[מב]ה?)?$name").find(asked.text)
                    ?: continue
                return asked.without(match).copy(filters = asked.filters.copy(category = folder.id), labels = asked.labels + (AskedKind.CATEGORY to folder.name))
            }
            return null
        }

        private val aliases = listOf(
            "whatsapp" to "whats\\s?app|ווטסאפ|וואטסאפ|וואטס\\s?אפ|ווצאפ|וואצאפ|ווטצאפ|וואטצאפ|וואטסאפ",
            "telegram" to "telegram|טלגרם",
            "teams" to "(?:microsoft\\s+)?teams|טימס",
            "meet" to "(?:google\\s+)?meet|מיט",
            "zoom" to "zoom|זום",
            "signal" to "signal|סיגנל",
            "messenger" to "messenger|מסנג'?ר",
            "viber" to "viber|וייבר",
            "skype" to "skype|סקייפ",
        )

        private fun app(asked: AskedSearch, known: Known): AskedSearch? {
            val labels = known.apps.values.distinct().sortedByDescending { it.length }
            fun has(label: String, word: String) = word in label.lowercase(Locale.ROOT).split(' ')
            val groups = labels.filter { ' ' in it.trim() }.map { Regex.escape(it.trim()) to listOf(it) } +
                aliases.map { (word, pattern) -> pattern to labels.filter { has(it, word) } } +
                labels.filter { ' ' !in it.trim() }.map { Regex.escape(it.trim()) to listOf(it) }
            for ((pattern, named) in groups) {
                if (named.isEmpty()) continue
                val any = "(?:$pattern)"
                val match = words("$any(?=\\s+(?:$EN_CALL)(?!\\p{L}))|(?<=(?:calls?|conversations?|recordings?)\\s)(?:on|in|via|over|from)\\s+$any|(?<=(?:שיחות|שיחת|שיחה|הקלטות|הקלטת)\\s)(?:[במ]-?)?$any").find(asked.text) ?: continue
                val same = known.apps.filterValues { it in named }.keys
                return asked.without(match).copy(filters = asked.filters.copy(apps = same), labels = asked.labels + (AskedKind.APP to named.last()))
            }
            return null
        }

        private class Token(val range: IntRange, val word: String)

        private val token = Regex("[\\p{L}\\p{N}'\"׳״’]+")
        private fun norms(vararg words: String) = words.map(TextNorm::normalizeText).toSet()
        private val talk = norms(
            "call", "calls", "conversation", "conversations", "recording", "recordings", "talk", "talks", "talked", "spoke", "speak", "speaking", "chat", "chatted",
            "שיחה", "שיחות", "שיחת", "השיחה", "השיחות", "הקלטה", "הקלטות", "ההקלטה", "דיברתי", "דיברנו", "דיבר", "דיברה", "שדיברתי", "שדיברנו", "כשדיברתי", "כשדיברנו", "לדבר", "שוחחתי",
            "ארוכה", "ארוכות", "קצרה", "קצרות", "נכנסת", "נכנסות", "יוצאת", "יוצאות",
        )
        private val link = norms("with", "to", "from", "עם", "של", "אל")
        private val opening = norms("with", "from", "עם")
        private val attached = talk + norms("התקשרתי", "התקשרנו", "צלצלתי", "שהתקשרתי", "כשהתקשרתי")
        private val reach = norms("called", "phoned", "told", "asked")
        private val says = norms(
            "called", "phoned", "rang", "said", "say", "says", "told", "tell", "asked", "ask", "wanted", "want", "wants", "promised", "explained", "mentioned",
            "אמר", "אמרה", "אמרו", "סיפר", "סיפרה", "ביקש", "ביקשה", "רצה", "רצתה", "התקשר", "התקשרה", "הסביר", "הסבירה", "הבטיח", "הבטיחה", "שאל", "שאלה", "צלצל", "צלצלה",
        )
        private val heSays = says.filter { it[0] in 'א'..'ת' }.toSet() - norms("שאלה")
        private val fillers = norms("the", "my", "our", "a", "an")
        private val never = fillers + talk + link + says + norms(
            "me", "you", "him", "her", "us", "them", "it", "he", "she", "we", "they", "i", "about", "on", "in", "and", "or", "of", "for", "who", "what", "someone", "somebody",
            "על", "לי", "לו", "לה", "לך", "לנו", "אני", "הוא", "היא", "הם", "אתה", "את", "זה", "מי", "מה", "לא", "כן", "גם", "או", "כל", "לגבי", "לפני", "אחרי", "מישהו", "מישהי",
        )
        private val family = norms("אמא", "אבא", "סבא", "סבתא", "אח", "אחי", "אחות", "אחותי", "mom", "mum", "mother", "dad", "father", "grandma", "grandpa", "brother", "sister")
        private val belongs = norms("של", "of", "and", "ו")
        private val notAName = Regex("^ל$HE_NOT\$|^מ(?:אוד|מש|תי|י|ה|זה|אז)\$")

        private fun tokens(text: String): List<Token> = token.findAll(text).map { Token(it.range, TextNorm.normalizeText(it.value)) }.filter { it.word.isNotEmpty() }.toList()

        private class Named(val size: Int, val people: List<Known.Person>)

        private fun within(form: List<String>, name: List<String>): Boolean {
            var at = 0
            for (word in name) if (at < form.size && word == form[at]) at++
            return at == form.size
        }

        private fun named(words: List<String>, known: Known): Named? {
            for (n in minOf(5, words.size) downTo 1) {
                val said = words.take(n)
                if (said.all { it in never } || said.last() in never) continue
                val forms = listOfNotNull(said, said.first().takeIf { it.length > 3 && it[0] == 'ה' }?.let { listOf(it.drop(1)) + said.drop(1) })
                for (form in forms) {
                    val whole = known.people.filter { it.words == form }
                    if (whole.isEmpty()) continue
                    val longer = if (form.any { it in family }) emptyList() else known.people.filter { it.saved && it.words.size > form.size && it.words.take(form.size) == form && it.words[form.size] !in belongs }
                    return Named(n, whole + longer)
                }
                for (form in forms) {
                    if (form.sumOf { it.length } < 2) continue
                    val part = known.people.filter { person -> person.saved && within(form, person.words) }
                    if (part.isNotEmpty()) return Named(n, part)
                }
            }
            return null
        }

        private fun contact(asked: AskedSearch, known: Known): AskedSearch? {
            if (known.people.isEmpty()) return null
            val tokens = tokens(asked.text)
            fun found(named: Named, from: Int, start: Int, end: Int): AskedSearch {
                val titles = named.people.map { it.title }.distinct()
                val label = titles.singleOrNull() ?: asked.text.substring(from, end + 1)
                return asked.copy(
                    text = asked.text.replaceRange(start, end + 1, " "),
                    filters = asked.filters.copy(people = named.people.map { it.key }.toSet()),
                    labels = asked.labels + (AskedKind.CONTACT to label),
                )
            }
            for (i in tokens.indices) {
                val before = tokens.getOrNull(i - 1)?.word
                if (i > 0 && before in attached && !tokens[i].word.contains(notAName) && tokens[i].word.length > 2 && tokens[i].word[0] in "למ") {
                    val rest = tokens.drop(i).map { it.word }
                    val bareWord = rest.first().drop(1)
                    named(listOf(bareWord) + rest.drop(1), known)?.let { return found(it, tokens[i].range.first + 1, tokens[i].range.first, tokens[i + it.size - 1].range.last) }
                }
                var j = i
                while (j < tokens.size && tokens[j].word in fillers) j++
                if (j >= tokens.size) break
                val linked = before != null && before in link && (tokens.getOrNull(i - 2)?.word?.let { it in talk } ?: (before in opening))
                val told = before != null && (before in reach || before in heSays)
                val named = named(tokens.drop(j).map { it.word }, known) ?: continue
                val end = tokens[j + named.size - 1].range.last
                val speaks = tokens.getOrNull(j + named.size)?.word?.let { it in says } == true
                val full = named.size > 1 && named.people.any { it.saved && it.words.size == named.size }
                if (linked) return found(named, tokens[j].range.first, tokens[i - 1].range.first, end)
                if (full && before != null && before in link) return found(named, tokens[j].range.first, tokens[i - 1].range.first, end)
                if (told || speaks || full) return found(named, tokens[j].range.first, tokens[i].range.first, end)
            }
            return null
        }

        private val readers = listOf(
            Reader(AskedKind.LENGTH, ::length),
            Reader(AskedKind.APP, ::app),
            Reader(AskedKind.CATEGORY, ::category),
            Reader(AskedKind.CONTACT, ::contact),
            Reader(AskedKind.DIRECTION, ::direction),
        )
    }
}
