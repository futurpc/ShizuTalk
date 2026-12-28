package app.shizutalk.data

import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ShareNames {
    private const val MAX_PERSON = 40
    private val LETTERS = mapOf('ß' to "ss", 'æ' to "ae", 'Æ' to "AE", 'ø' to "o", 'Ø' to "O", 'œ' to "oe", 'Œ' to "OE", 'ł' to "l", 'Ł' to "L", 'đ' to "d", 'Đ' to "D", 'þ' to "th", 'Þ' to "Th", 'ı' to "i")
    private val DROP = Regex("[\\p{M}\\p{So}\\p{Sk}\\p{Cf}\\p{Cc}\\p{Co}\\p{Cs}]")
    private val UNSAFE = Regex("[^A-Za-z0-9 .,'&()_+-]")

    fun base(call: CallRecord, zone: TimeZone = TimeZone.getDefault()): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.ROOT).apply { timeZone = zone }
        val who = person(call.title) ?: number(call.number)
        return listOfNotNull("ShizuTalk", format.format(Date(call.startedAt)), who).joinToString(" ")
    }

    fun person(title: String?): String? {
        if (title.isNullOrBlank()) return null
        val plain = Normalizer.normalize(title, Normalizer.Form.NFKD).replace(DROP, "")
            .map { LETTERS[it] ?: it.toString() }.joinToString("")
        if (plain.any { it.code > 0x7f && (Character.isLetterOrDigit(it)) }) return null
        val safe = plain.replace(UNSAFE, " ").replace(Regex("\\s+"), " ").trim().trim('.', '-', ' ')
        if (safe.none { it.isLetterOrDigit() }) return null
        return safe.take(MAX_PERSON).trimEnd('.', '-', ' ')
    }

    fun number(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.mapNotNull { c -> Character.digit(c, 10).takeIf { it >= 0 }?.let { '0' + it } }.joinToString("")
        if (digits.isEmpty()) return null
        return (if (raw.trimStart().startsWith("+")) "+" else "") + digits
    }
}
