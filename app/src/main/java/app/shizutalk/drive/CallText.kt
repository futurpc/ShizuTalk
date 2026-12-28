package app.shizutalk.drive

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import app.shizutalk.ui.formatDuration

object CallText {
    const val MIME = "text/plain"
    private val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val BREAKS = Regex("\\s*[\\r\\n\\u2028\\u2029]+\\s*")

    class Words(
        val me: String,
        val them: String,
        val incoming: String,
        val outgoing: String,
        val call: String,
        val imported: String,
        val summary: String,
        val transcript: String,
        val date: (Long) -> String,
        val duration: (String) -> String,
        val category: (String) -> String,
        val clock: (Long) -> String = ::formatDuration,
    )

    fun wanted(call: CallRecord, transcript: Transcript?): Boolean =
        !call.summary.isNullOrBlank() || transcript?.segments?.any { it.text.isNotBlank() } == true

    fun render(call: CallRecord, transcript: Transcript?, category: String?, words: Words): String = buildString {
        val title = oneLine(call.title)
        appendLine(title)
        call.number?.takeIf { it.isNotBlank() && it != title }?.let(::appendLine)
        call.headline?.takeIf { it.isNotBlank() }?.let { appendLine(oneLine(it)) }
        appendLine(
            if (call.imported && call.importKey != null) words.imported else when (call.direction) {
                Direction.INCOMING -> words.incoming
                Direction.OUTGOING -> words.outgoing
                Direction.UNKNOWN -> words.call
            },
        )
        appendLine(words.date(call.startedAt))
        if (call.durationMs > 0) appendLine(words.duration(words.clock(call.durationMs)))
        category?.takeIf { it.isNotBlank() }?.let { appendLine(words.category(it)) }
        call.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            appendLine()
            appendLine(words.summary)
            appendLine(plainSummary(summary).trim('\n'))
        }
        val lines = transcript?.segments.orEmpty().filter { it.text.isNotBlank() }
        if (lines.isNotEmpty()) {
            appendLine()
            appendLine(words.transcript)
            lines.forEach { s ->
                val who = when (s.speaker) {
                    Speaker.ME -> words.me
                    Speaker.THEM -> call.name ?: words.them
                    Speaker.UNKNOWN -> null
                }
                val text = oneLine(s.text)
                appendLine(if (who != null) "[${words.clock(s.startMs)}] $who: $text" else "[${words.clock(s.startMs)}] $text")
            }
        }
    }

    fun encode(call: CallRecord, transcript: Transcript?, category: String?, words: Words): ByteArray =
        BOM + render(call, transcript, category, words).encodeToByteArray()

    fun plainSummary(summary: String): String =
        summary.lines().joinToString("\n") { l -> if (l.trimStart().startsWith("☐")) "• " + l.trimStart().removePrefix("☐").trim() else l }

    private fun oneLine(text: String): String = text.trim().replace(BREAKS, " ")
}
