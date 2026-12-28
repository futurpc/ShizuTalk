package app.shizutalk.calls

object CallerName {
    data class Notice(val title: String?, val text: String?, val rank: Int = 0)

    private const val MAX_NAME = 80
    private val RECORD = Regex("^\\s*NotificationRecord\\(")
    private val TITLE = Regex("^\\s*android\\.title=[A-Za-z]+ \\((.*)\\)\\s*$")
    private val TEXT = Regex("^\\s*android\\.text=[A-Za-z]+ \\((.*)\\)\\s*$")
    private const val STYLE = "Notification\$CallStyle"
    private const val ONGOING = "android.callType=Integer (2)"
    private val MARKS = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val STATUS = Regex(
        "(?<!\\p{L})(calls?|calling|ringing|meeting|huddle|connecting|llamada|chamada|ligação|chiamata|anruf|gespräch|gesprek|oproep|appel|połączenie|panggilan|cuộc gọi|arama|araması|çağrı|çağrısı|звонок|вызов|звонит|дзвінок|виклик|कॉल|مكالمة|المكالمة|اتصال|تماس|שיחה|שיחת|מתקשר|מתקשרת)(?!\\p{L})|通話|通话|着信|来电|來電|呼叫|통화|전화",
        RegexOption.IGNORE_CASE,
    )

    fun parse(dump: String): List<Notice> {
        val notices = mutableListOf<Notice>()
        for (line in dump.lineSequence()) {
            if (RECORD.containsMatchIn(line)) {
                notices.add(Notice(null, null))
                continue
            }
            val last = notices.lastOrNull() ?: continue
            val title = TITLE.find(line)?.groupValues?.get(1)?.let(::clean)
            val text = TEXT.find(line)?.groupValues?.get(1)?.let(::clean)
            notices[notices.lastIndex] = when {
                title != null -> last.copy(title = title)
                text != null -> last.copy(text = text)
                STYLE in line -> last.copy(rank = maxOf(last.rank, 1))
                ONGOING in line -> last.copy(rank = 2)
                else -> last
            }
        }
        return notices.distinct()
    }

    private fun clean(value: String): String? = value.replace(MARKS, "").trim().takeIf { it.isNotEmpty() && it.length <= MAX_NAME }

    fun pick(notices: List<Notice>, appName: String, isContact: (String) -> Boolean): String? {
        val sorted = notices.sortedByDescending { it.rank }
        sorted.flatMap { listOfNotNull(it.title, it.text) }.distinct().firstOrNull(isContact)?.let { return it }
        return sorted.firstNotNullOfOrNull { notice ->
            notice.title?.takeUnless { it.equals(appName, ignoreCase = true) || STATUS.containsMatchIn(it) }
        }
    }
}
