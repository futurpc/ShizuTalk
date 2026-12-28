package app.shizutalk.data

import app.shizutalk.search.TextNorm
import java.text.Normalizer

class SaidWords(text: String) {
    private val tokens = tokens(text)
    private val joined by lazy(LazyThreadSafetyMode.NONE) { tokens.joinToString("") }

    fun has(phrase: String): Boolean {
        val wanted = tokens(phrase)
        if (wanted.isEmpty()) return false
        if (wanted.any(::unspaced)) return joined.contains(wanted.joinToString(""))
        return (0..tokens.size - wanted.size).any { at -> wanted.indices.all { said(tokens[at + it], wanted[it]) } }
    }

    companion object {
        private const val ENDING = 2
        private const val LONG_ENOUGH = 4
        private const val SHORTEST_PREFIXED = 3
        private val GAP = Regex("[^\\p{L}\\p{M}\\p{N}'\"’׳״]+")
        private val HEBREW = Regex("^[ושהבלכמ]{1,3}")
        private val HEBREW_SHORT = Regex("^[ושהבלכ]{1,3}")
        private val LATIN_ENDINGS = setOf("s", "es", "e", "n", "en", "er", "x")
        private val ARABIC = Regex("^[وف]?(?:[بك]?ال|لل|[بلك])?")

        fun parse(text: String): List<String> =
            text.split(',', '\n', '،', '、', ';').map { it.trim() }.filter { tokens(it).isNotEmpty() }.distinctBy(::tokens)

        private fun tokens(text: String): List<String> = text.split(GAP).flatMap { token ->
            if (unspaced(token) || token.any { Character.getType(it) == Character.COMBINING_SPACING_MARK.toInt() || Character.UnicodeScript.of(it.code) == Character.UnicodeScript.DEVANAGARI }) {
                listOf(Normalizer.normalize(token, Normalizer.Form.NFKC).lowercase())
            } else {
                TextNorm.normalizeText(token).split(' ')
            }
        }.filter { it.isNotEmpty() }

        private fun unspaced(token: String): Boolean = token.codePoints().anyMatch {
            when (Character.UnicodeScript.of(it)) {
                Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.THAI -> true
                else -> false
            }
        }

        private fun said(token: String, word: String): Boolean {
            if (starts(token, word)) return true
            if (word.length < SHORTEST_PREFIXED) return false
            val prefixes = when (Character.UnicodeScript.of(word.first().code)) {
                Character.UnicodeScript.HEBREW -> if (word.length < LONG_ENOUGH) HEBREW_SHORT else HEBREW
                Character.UnicodeScript.ARABIC -> ARABIC
                else -> return false
            }
            val most = prefixes.find(token)?.value?.length ?: 0
            return (1..most).any { starts(token.substring(it), word) }
        }

        private fun starts(token: String, word: String): Boolean {
            if (token == word) return true
            if (word.length < LONG_ENOUGH || word.last().isDigit()) return false
            if (!token.startsWith(word)) return false
            if (Character.UnicodeScript.of(word.last().code) == Character.UnicodeScript.LATIN) return token.substring(word.length) in LATIN_ENDINGS
            return token.length - word.length <= ENDING
        }
    }
}
