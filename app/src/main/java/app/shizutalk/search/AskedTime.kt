package app.shizutalk.search

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

data class AskedTime(val text: String, val fromMs: Long? = null, val toMs: Long? = null) {
    val dated: Boolean get() = fromMs != null

    companion object {
        fun of(
            query: String,
            now: Long = System.currentTimeMillis(),
            zone: ZoneId = ZoneId.systemDefault(),
            weekStart: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek,
            open: Boolean = true,
        ): AskedTime {
            fun clean(text: String) = if (open) Companion.clean(text) else text.replace(spaces, " ").trim()
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val asked = query.replace(spaces, " ")
            for (rule in rules) {
                val match = rule.pattern.find(asked) ?: continue
                val (from, until) = rule.days(match, Today(today, weekStart)) ?: continue
                val to = if (since.containsMatchIn(match.value)) today else until
                val kept = rule.keep?.let { match.groupValues[it] }.orEmpty()
                val rest = clean(asked.replaceRange(match.range, " $kept "))
                return AskedTime(
                    rest,
                    from.atStartOfDay(zone).toInstant().toEpochMilli(),
                    to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1,
                )
            }
            return AskedTime(clean(query))
        }

        internal fun clean(text: String): String {
            val tidy = text.replace(spaces, " ").trim { it.isWhitespace() || it in ",.;:-?!" }
            return openers.fold(tidy) { t, opener -> t.replaceFirst(opener, "") }.trim()
        }

        private class Today(val date: LocalDate, val weekStart: DayOfWeek) {
            val week: LocalDate get() = date.with(TemporalAdjusters.previousOrSame(weekStart))
            fun last(days: Long) = date.minusDays(days) to date
            fun around(days: Long, slack: Long) = date.minusDays(days + slack) to date.minusDays((days - slack).coerceAtLeast(0))
        }

        private class Rule(pattern: String, val keep: Int? = null, val days: (MatchResult, Today) -> Pair<LocalDate, LocalDate>?) {
            val pattern = Regex("(?<![\\p{L}\\p{N}])(?<!$NOT_AFTER)(?:$pattern)(?![\\p{L}\\p{N}]|['’]\\p{L}|\\s+of\\s)", RegexOption.IGNORE_CASE)
        }

        private enum class Span(val days: Long, val slack: Long, val few: LongRange) {
            DAY(1, 1, 2L..8L), WEEK(7, 4, 10L..45L), MONTH(30, 15, 45L..200L), YEAR(365, 120, 500L..2000L)
        }

        private const val NOT_AFTER = "סוף |סופי |ראש |אמצע |תחילת |פרשת |עובד |עובדת |סדר |עד |מנת |שעות "

        private val spaces = Regex("\\s+")
        private val since = Regex("^(?:since|מאז)\\s", RegexOption.IGNORE_CASE)

        private val openers = listOf(
            Regex("^(?:find(?:\\s+me)?|show\\s+me)\\s+(?=\\S)", RegexOption.IGNORE_CASE),
            Regex("^(?:(?:find|show)\\s+(?:me\\s+)?)?(?:(?:a|the|my|that)\\s+)?(?:phone\\s+)?(?:calls?|conversations?)\\s+(?:about|regarding|on)\\s+(?=\\S)", RegexOption.IGNORE_CASE),
            Regex("^(?:את\\s+)?ה?שיח(?:ה|ת|ות)\\s+(?:לגבי|על|בנושא|בעניין|אודות)\\s+(?=\\S)"),
            Regex("^(?:about|regarding|לגבי|על|בנושא|בעניין|אודות)\\s+(?=\\S)", RegexOption.IGNORE_CASE),
        )

        private val numbers = mapOf(
            "a" to 1, "an" to 1, "one" to 1, "two" to 2, "a couple of" to 2, "couple of" to 2, "three" to 3, "four" to 4, "five" to 5,
            "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
            "שני" to 2, "שתי" to 2, "שלושה" to 3, "שלוש" to 3, "שלושת" to 3, "ארבעה" to 4, "ארבע" to 4, "ארבעת" to 4,
            "חמישה" to 5, "חמש" to 5, "חמשת" to 5, "שישה" to 6, "שש" to 6, "ששת" to 6, "שבעה" to 7, "שבע" to 7, "שמונה" to 8,
            "תשעה" to 9, "תשע" to 9, "עשרה" to 10, "עשר" to 10,
        )

        private val few = setOf("few", "a few", "several", "כמה", "מספר")

        private val spans = mapOf(
            "day" to Span.DAY, "week" to Span.WEEK, "month" to Span.MONTH, "year" to Span.YEAR,
            "days" to Span.DAY, "weeks" to Span.WEEK, "months" to Span.MONTH, "years" to Span.YEAR,
            "יום" to Span.DAY, "שבוע" to Span.WEEK, "חודש" to Span.MONTH, "שנה" to Span.YEAR,
            "ימים" to Span.DAY, "שבועות" to Span.WEEK, "חודשים" to Span.MONTH, "שנים" to Span.YEAR,
            "יומיים" to Span.DAY, "שבועיים" to Span.WEEK, "חודשיים" to Span.MONTH, "שנתיים" to Span.YEAR,
        )

        private val pairs = setOf("יומיים", "שבועיים", "חודשיים", "שנתיים")

        private val months = listOf(
            listOf("january", "ינואר"), listOf("february", "פברואר"), listOf("march", "מרץ", "מרס"), listOf("april", "אפריל"),
            listOf("may", "מאי"), listOf("june", "יוני"), listOf("july", "יולי"), listOf("august", "אוגוסט"),
            listOf("september", "ספטמבר"), listOf("october", "אוקטובר"), listOf("november", "נובמבר"), listOf("december", "דצמבר"),
        )

        private fun span(word: String) = spans.getValue(word.lowercase(Locale.ROOT))

        private fun count(word: String): Long? = word.toLongOrNull()?.takeIf { it in 1..400 } ?: numbers[word.lowercase(Locale.ROOT).replace(spaces, " ")]?.toLong()

        private fun rolling(amount: String, unit: String, today: Today): Pair<LocalDate, LocalDate>? {
            val span = span(unit)
            val n = when {
                unit in pairs -> 2L
                amount.isBlank() || amount.lowercase(Locale.ROOT) in few -> return today.last(span.few.last.coerceAtLeast(7))
                else -> count(amount) ?: return null
            }
            return today.last(span.days * n)
        }

        private fun ago(amount: String, unit: String, today: Today): Pair<LocalDate, LocalDate>? {
            val span = span(unit)
            if (amount.lowercase(Locale.ROOT).replace(spaces, " ") in few) return today.date.minusDays(span.few.last) to today.date.minusDays(span.few.first)
            val n = if (unit in pairs) 2L else if (amount.isBlank()) 1L else count(amount) ?: return null
            return if (span == Span.DAY && n == 1L) today.around(1, 0) else today.around(span.days * n, span.slack)
        }

        private fun previous(unit: String, today: Today): Pair<LocalDate, LocalDate> = when (span(unit)) {
            Span.DAY -> today.around(1, 0)
            Span.WEEK -> today.week.minusWeeks(1) to today.week.minusDays(1)
            Span.MONTH -> today.date.withDayOfMonth(1).let { it.minusMonths(1) to it.minusDays(1) }
            Span.YEAR -> today.date.withDayOfYear(1).let { it.minusYears(1) to it.minusDays(1) }
        }

        private fun current(unit: String, today: Today): Pair<LocalDate, LocalDate> = when (span(unit)) {
            Span.DAY -> today.last(0)
            Span.WEEK -> today.week to today.date
            Span.MONTH -> today.date.withDayOfMonth(1) to today.date
            Span.YEAR -> today.date.withDayOfYear(1) to today.date
        }

        private fun named(month: String, today: Today): Pair<LocalDate, LocalDate> {
            val number = months.indexOfFirst { month.lowercase(Locale.ROOT) in it } + 1
            val first = LocalDate.of(today.date.year, number, 1).let { if (it > today.date) it.minusYears(1) else it }
            return first to first.plusMonths(1).minusDays(1)
        }

        private const val IN = "(?:(?:from|in|during|over|within|since)\\s+)?"
        private const val COUNT = "\\d{1,3}|an?\\s+few|few|several|(?:a\\s+)?couple\\s+of|an?|one|two|three|four|five|six|seven|eight|nine|ten"
        private const val ENDS = "(?=\\s*$|\\s*[,.;:?!]|\\s+(?:לגבי|על|עם|בנושא|בעניין|אודות|בערך)\\s)"
        private const val HE_IN = "(?:(?:מאז|של|במשך)\\s+)?"
        private val heCount = "\\d{1,3}|כמה|מספר|" + numbers.keys.filter { it[0] in 'א'..'ת' }.sortedByDescending { it.length }.joinToString("|")

        private val enMonths = months.joinToString("|") { it[0] }
        private val heMonths = months.joinToString("|") { it.drop(1).joinToString("|") }

        private val rules = listOf(
            Rule("$IN(?:the\\s+)?(?:last|past)\\s+($COUNT)\\s+(days|weeks|months|years)") { m, t -> rolling(m.groupValues[1], m.groupValues[2], t) },
            Rule("$IN(?:the\\s+)?(?:last|past)\\s+(days|weeks|months)") { m, t -> rolling("", m.groupValues[1], t) },
            Rule("(?:(?:from|since)\\s+)?($COUNT)\\s+(days?|weeks?|months?|years?)\\s+ago") { m, t -> ago(m.groupValues[1], m.groupValues[2], t) },
            Rule("$IN(?:the\\s+(?:last|past)|past)\\s+(week|month|year)") { m, t -> rolling("1", m.groupValues[1], t) },
            Rule("${IN}last\\s+(week|month|year)") { m, t -> previous(m.groupValues[1], t) },
            Rule("${IN}this\\s+(week|month|year)") { m, t -> current(m.groupValues[1], t) },
            Rule("(?:(?:from|since)\\s+)?(?:the\\s+)?day\\s+before\\s+yesterday") { _, t -> t.around(2, 0) },
            Rule("(?:(?:from|since)\\s+)?yesterday") { _, t -> t.around(1, 0) },
            Rule("(?:from\\s+)?today") { _, t -> t.last(0) },
            Rule("(calls?)\\s+(?:in\\s+(?:$enMonths)|from\\s+(?!(?:april|may|june|august)\\b)(?:$enMonths))", keep = 1) { m, t -> named(m.value.substringAfterLast(' '), t) },
            Rule("$HE_IN[במה]{0,2}-?\\s*(?:($heCount)\\s+)?ה?(ימים|שבועות|חודשים|שנים)\\s+ה?אחרונ(?:ים|ות)") { m, t -> rolling(m.groupValues[1], m.groupValues[2], t) },
            Rule("$HE_IN[במה]{0,2}(יומיים|שבועיים|חודשיים|שנתיים)\\s+ה?אחרונ(?:ים|ות)") { m, t -> rolling("", m.groupValues[1], t) },
            Rule("$HE_IN[במה]{0,2}(שבוע|חודש|שנה)\\s+ה?אחרו(?:ן|נה)") { m, t -> rolling("1", m.groupValues[1], t) },
            Rule("$HE_IN[במה]{0,2}(שבוע|חודש|שנה)\\s+(?:ש?עברה?|ה?קוד(?:ם|מת))") { m, t -> previous(m.groupValues[1], t) },
            Rule("מ?לפני\\s+(?:כ-?)?(?:($heCount)\\s+)?(ימים|שבועות|חודשים|שנים)") { m, t -> if (m.groupValues[1].isEmpty()) null else ago(m.groupValues[1], m.groupValues[2], t) },
            Rule("מ?לפני\\s+(?:כ-?)?(יומיים|שבועיים|חודשיים|שנתיים)") { m, t -> ago("", m.groupValues[1], t) },
            Rule("מ?לפני\\s+(?:כ-?)?(יום|שבוע|חודש|שנה)$ENDS") { m, t -> ago("", m.groupValues[1], t) },
            Rule("(?:מ|(?:של|מאז)\\s+)?שלשום") { _, t -> t.around(2, 0) },
            Rule("(?:מ|(?:של|מאז)\\s+)?אתמול") { _, t -> t.around(1, 0) },
            Rule("(?:מ|של\\s+)?היום(?!\\s+ה)") { _, t -> t.last(0) },
            Rule("(?:מ|של\\s+)?ה(שבוע|חודש)(?:\\s+(?:הזה|הנוכחי))?(?!\\s+ה)") { m, t -> current(m.groupValues[1], t) },
            Rule("(ה?שיח(?:ה|ות))\\s+(?:[מב]חודש\\s+|ב|מ(?!יוני|יולי|מאי))($heMonths)", keep = 1) { m, t -> named(m.groupValues[2], t) },
        )
    }
}
