package app.shizutalk.search

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Segment
import java.security.MessageDigest

class Piece(val text: String, val title: String?, val startMs: Long) {
    val input: String get() = if (title == null) text else "$title: $text"
    val hash: Long by lazy(LazyThreadSafetyMode.NONE) { Pieces.hash(input) }
}

object Pieces {
    const val SIZE = 500

    private class Part(val text: String, val startMs: Long)

    fun titleOf(call: CallRecord): String? =
        call.customName?.trim()?.takeIf { it.isNotEmpty() } ?: call.name?.trim()?.takeIf { it.isNotEmpty() }

    fun of(segments: List<Segment>, title: String?, size: Int = SIZE): List<Piece> {
        val out = mutableListOf<Piece>()
        var current = listOf<Part>()
        fun close() {
            out += Piece(current.joinToString("\n") { it.text }, title, current.first().startMs)
        }
        for (part in parts(segments, size)) {
            if (current.isNotEmpty() && lengthOf(current) + part.text.length > size) {
                close()
                val tail = if (current.size > 1) current.takeLast(1) else emptyList()
                current = if (lengthOf(tail) + part.text.length <= size) tail else emptyList()
            }
            current = current + part
        }
        if (current.isNotEmpty()) close()
        return out
    }

    private fun lengthOf(parts: List<Part>): Int = parts.sumOf { it.text.length + 1 }

    private fun parts(segments: List<Segment>, size: Int): List<Part> = buildList {
        for (segment in segments) {
            var text = segment.text
            while (text.length > size) {
                val space = text.lastIndexOf(' ', size - 1)
                val cut = if (space > 0) space else if (text[size - 1].isHighSurrogate()) size - 1 else size
                add(Part(text.substring(0, cut), segment.startMs))
                text = text.substring(cut).trim()
            }
            if (text.isNotBlank()) add(Part(text, segment.startMs))
        }
    }

    fun hash(text: String): Long {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray())
        return digest.take(8).fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xff) }
    }
}
