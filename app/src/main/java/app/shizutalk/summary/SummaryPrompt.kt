package app.shizutalk.summary

import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import java.util.Locale

object SummaryPrompt {
    const val CALLER = "Caller"

    fun languageName(code: String): String? {
        if (code == "auto" || code.isBlank()) return null
        val c = if (code == "iw") "he" else code
        val locale = Locale.forLanguageTag(c)
        val name = if (locale.script.isEmpty()) locale.getDisplayLanguage(Locale.ENGLISH) else locale.getDisplayName(Locale.ENGLISH)
        return name.takeIf { it.isNotBlank() }
    }

    private fun languageRule(language: String?) = if (language != null) {
        "Write everything in $language, the language of the call."
    } else {
        "Write everything in the same language the people in the call speak."
    }

    private fun outcomeRule() =
        "State only what actually happened in the call. An option read out by a menu, an offer or a plan is not something that happened: never say a menu option was chosen unless the transcript shows it, and write plans in the future tense, such as \"The electrician will come next week\", never as if they already happened. Check the tense of every verb in every language: a visit, delivery, payment or call that was arranged for after the call is something that will happen, not something that happened."

    private fun header(language: String?): String = """
        You summarize phone calls for the person who recorded them, called "Me" in the transcript.
        ${languageRule(language)}
        Use only what is said in the transcript. Never add a name, number, date, amount or place that is not in it.
        The transcript comes from speech recognition, so some words may be wrong; do not repeat obvious mistakes.
    """.trimIndent()

    fun system(language: String?): String = header(language) + "\n" + """
        Keep it very short. Write one plain sentence of at most 15 words saying what the call was about and its main outcome, such as what was agreed or decided.
        ${outcomeRule()}
        After the sentence you may add up to 2 lines that start with "• ", only for details Me will need later that are not in the sentence: when (an agreed date, time or deadline), where (an address), how much (an amount or price), or a reference number. Never a website, a phone menu, opening hours, a waiting time, advice or a way to get in touch.
        Each line starts with a word or two, in the language of the call, that name what the detail is for, like the examples below, and then gives it. Never start a line with a bare day, date, time or number.
        When there are more details than lines, keep when, where and how much, and put details of the same thing on one line, such as the time and the price of one visit.
        If there is no such detail, write only the sentence. Never write a line to say that something is missing.
        If the call reached an automated line, a recorded menu or voicemail, say so in the sentence together with what happened, such as whether a person answered. Never list menu options or opening hours.
        Leave out greetings, small talk, feelings and what Me will do after the call. Write from the recorder's side and never use the word "Me". Never start with a name or a label followed by a colon. Write no headings.
        Two examples of the format, from other calls:
        Called the gas company's automated line and gave up before reaching anyone.
        Booked a car service at the garage.
        • Service Friday 8:00, 120 dollars
        • Report by email by June 3
    """.trimIndent()

    fun localSystem(language: String?): String = header(language) + "\n" + """
        Write exactly one plain sentence of at most 15 words saying what the call was about and its main outcome, such as what was agreed or decided. If a date, time or amount was agreed in the call, you may include it in the sentence. Write nothing after the sentence.
        ${outcomeRule()}
        If the call reached an automated line, a recorded menu or voicemail, say so together with what happened. Never list menu options or opening hours.
        Write from the recorder's side and never use the word "Me". Never start with a name or a label followed by a colon.
    """.trimIndent()

    const val MAX_FACTS = 2

    fun maxFacts(local: Boolean): Int = if (local) 0 else MAX_FACTS

    fun headlineSystem(language: String?): String = """
        You write a very short description of a phone call for a list of calls. You are given the call's summary.
        Use 3 to 7 words that say what the call was about. Use only what is in the summary.
        Write no period at the end, no quotes, no label, and no names unless the summary has them.
        Two examples of the length, from other calls:
        Plumber visit Tuesday 10am
        Catching up with an old friend
        ${if (language != null) "Write the description in $language, the language of the summary, even though the examples are in English." else "Write the description in the same language as the summary, even though the examples are in English."}
    """.trimIndent()

    fun summaryBody(summary: String): String =
        summary.lines().filterNot { it.trimStart().startsWith("☐") }.joinToString("\n").trim()

    private val headlineLabel = Regex("""^(description|headline|title|summary|call|topic)\s*:\s*""", RegexOption.IGNORE_CASE)
    private val quotes = charArrayOf('"', '\'', '`', '“', '”', '„', '‘', '’', '«', '»', '״')
    private val firstSentence = Regex("""^(.+?[.!?])(\s|$)""")
    const val HEADLINE_MAX = 60

    fun headline(raw: String): String? {
        val line = raw.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        var t = line.trimStart('•', '-', '*', '☐', '#', ' ').replace(headlineLabel, "")
        t = t.trim().trim('*', '_', ' ').trim(*quotes).trim().trimEnd('.', '。', ' ').replace(Regex("""\s+"""), " ")
        if (t.isEmpty() || t.equals("NONE", ignoreCase = true)) return null
        return cap(t)
    }

    fun fallbackHeadline(summary: String): String? {
        val first = summary.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("☐") } ?: return null
        val line = first.removePrefix("•").trim()
        return headline(firstSentence.find(line)?.groupValues?.get(1) ?: line)
    }

    private fun cap(text: String): String {
        if (text.length <= HEADLINE_MAX) return text
        val cut = text.substring(0, HEADLINE_MAX)
        val space = cut.lastIndexOf(' ')
        val base = if (space >= HEADLINE_MAX / 2) cut.substring(0, space) else cut
        return base.trimEnd(',', ';', ':', ' ') + "…"
    }

    fun partSystem(language: String?): String = """
        You take notes on one part of a longer phone call, recorded by "Me".
        ${languageRule(language)}
        Use only what is said. Never invent anything.
        Write up to 6 short lines that each start with "• ": the key details from this part (names, dates, times, amounts, places, decisions, tasks).
    """.trimIndent()

    fun combineSystem(language: String?, local: Boolean = false): String = (if (local) localSystem(language) else system(language)) +
        "\nYou are given notes taken on each part of the call, in order, instead of the full transcript."

    fun transcriptText(segments: List<Segment>, them: String): String {
        val labeled = segments.any { it.speaker != Speaker.UNKNOWN }
        if (!labeled) return "Transcript (the two speakers are not marked):\n" + segments.joinToString(" ") { it.text }
        return segments.joinToString("\n") { s ->
            val who = when (s.speaker) {
                Speaker.ME -> "Me"
                Speaker.THEM -> them
                Speaker.UNKNOWN -> "Unknown"
            }
            "$who: ${s.text}"
        }
    }

    fun chunk(segments: List<Segment>, maxChars: Int, them: String): List<List<Segment>> {
        val chunks = ArrayList<List<Segment>>()
        var current = ArrayList<Segment>()
        var size = 0
        for (s in segments) {
            val pieces = if (s.text.length > maxChars) splitLong(s, maxChars) else listOf(s)
            for (p in pieces) {
                val len = transcriptText(listOf(p), them).length + 1
                if (current.isNotEmpty() && size + len > maxChars) {
                    chunks.add(current)
                    current = ArrayList()
                    size = 0
                }
                current.add(p)
                size += len
            }
        }
        if (current.isNotEmpty()) chunks.add(current)
        return chunks
    }

    private fun splitLong(s: Segment, maxChars: Int): List<Segment> {
        val words = s.text.split(' ')
        val out = ArrayList<Segment>()
        val sb = StringBuilder()
        for (w in words) {
            if (sb.isNotEmpty() && sb.length + 1 + w.length > maxChars - 40) {
                out.add(s.copy(text = sb.toString()))
                sb.clear()
            }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(w)
        }
        if (sb.isNotEmpty()) out.add(s.copy(text = sb.toString()))
        return out
    }

    private val leadLabel = Regex("""^([^:\d•☐]{1,30}):\s+(\S.*)$""")
    private val spaces = Regex("""\s+""")

    fun concise(summary: String, maxFacts: Int = MAX_FACTS, language: String? = null): String {
        val lines = summary.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("☐") }
        if (lines.isEmpty()) return ""
        val first = withoutLeadLabel(lines.first().removePrefix("•").trim())
        val facts = lines.drop(1).filter { it.startsWith("• ") && it.length > 2 && isFact(it, language) && !isMenuNoise(it) }.take(maxFacts)
        return (listOf(first) + facts).joinToString("\n")
    }

    private val menuNoise = listOf(
        "opening hours", "business hours", "office hours", "hours of operation", "open from", "open between",
        "wait time", "waiting time", "estimated wait", "hold time",
        "שעות פעילות", "שעות הפעילות", "שעות פתיחה", "שעות הפתיחה", "שעות קבלה", "שעות הקבלה",
        "זמן המתנה", "זמן ההמתנה",
    )

    fun isMenuNoise(line: String): Boolean {
        val text = line.lowercase()
        return menuNoise.any { it in text }
    }

    private val englishNumberWords = setOf(
        "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty", "thirty",
        "forty", "fifty", "sixty", "seventy", "eighty", "ninety", "hundred", "thousand", "million", "half", "quarter",
    )

    private val englishTimeWords = setOf(
        "noon", "midnight", "morning", "afternoon", "evening", "tonight", "tomorrow", "today", "yesterday",
        "day", "days", "week", "weeks", "weekend", "month", "months", "year", "years", "hour", "hours", "minute", "minutes",
        "am", "pm", "o'clock",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
    )

    private val hebrewNumberWords = setOf(
        "אחת", "אחד", "שתיים", "שתים", "שניים", "שני", "שתי", "שלוש", "שלושה", "שלושת", "ארבע", "ארבעה", "חמש", "חמישה",
        "שש", "שישה", "שבע", "שבעה", "שמונה", "תשע", "תשעה", "עשר", "עשרה", "עשרים", "שלושים", "ארבעים", "חמישים",
        "שישים", "שבעים", "שמונים", "תשעים", "מאה", "מאות", "מאתיים", "אלף", "אלפים", "אלפיים", "מיליון", "חצי", "רבע",
    )

    private val hebrewTimeWords = setOf(
        "מחר", "מחרתיים", "היום", "הערב", "הלילה", "אתמול", "בוקר", "צהריים", "צהרים", "ערב", "לילה",
        "יום", "ימים", "שבוע", "שבועות", "חודש", "חודשים", "שנה", "שנים", "שעה", "שעות", "דקה", "דקות",
        "ראשון", "שלישי", "רביעי", "חמישי", "שישי", "שבת",
        "ינואר", "פברואר", "מרץ", "מרס", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר",
    )

    private val englishFactWords = englishNumberWords + englishTimeWords
    private val hebrewFactWords = hebrewNumberWords + hebrewTimeWords

    private val hebrewPrefixes = "ובלמהשכ"
    private val wordSplit = Regex("""[^\p{L}'״"׳]+""")

    fun isFact(line: String, language: String?): Boolean {
        val text = line.removePrefix("•").trim()
        if (text.any { it.isDigit() || Character.getType(it) == Character.CURRENCY_SYMBOL.toInt() }) return true
        val code = when (language) { "iw" -> "he"; else -> language }
        val words = when (code) {
            "en" -> englishFactWords
            "he" -> hebrewFactWords + englishFactWords
            else -> return true
        }
        return text.lowercase().split(wordSplit).filter { it.isNotEmpty() }.any { w ->
            w in words || w.trim('\'', '"', '״', '׳') in words || (w.length > 2 && w[0] in hebrewPrefixes && (w.drop(1) in words ||
                (w.length > 3 && w[1] in hebrewPrefixes && w.drop(2) in words)))
        }
    }

    private fun withoutLeadLabel(line: String): String {
        val match = leadLabel.find(line) ?: return line
        val prefix = match.groupValues[1].trim()
        if (prefix.isEmpty() || prefix.split(spaces).size > 3) return line
        return match.groupValues[2]
    }

    private val label = Regex("""^(line\s*\d+|summary|follow-?ups?)\s*:\s*""", RegexOption.IGNORE_CASE)
    private val repeatedMarker = Regex("""^([•☐])(\s*[•☐*-])+\s+""")

    fun clean(raw: String): String {
        val seen = HashSet<String>()
        return raw.trim()
            .lines()
            .map { it.trimEnd() }
            .map { line ->
                var t = line.trimStart()
                if (t.startsWith("* ") || t.startsWith("- ")) t = "• " + t.substring(2)
                t = t.replace(repeatedMarker, "$1 ")
                val marker = t.take(2).takeIf { it == "• " || it == "☐ " }.orEmpty()
                marker + t.removePrefix(marker).replace(label, "")
            }
            .filter { it.isBlank() || seen.add(it.lowercase()) }
            .dropWhile { it.isBlank() }
            .filter { it.trim() != "•" && it.trim() != "☐" }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
