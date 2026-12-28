package app.shizutalk.data

data class CategoryMark(val symbol: String? = null, val color: String? = null, val emoji: String? = null) {
    val text: String?
        get() = when {
            symbol != null -> listOfNotNull(SYMBOL + symbol, color).joinToString(":")
            else -> emoji
        }

    companion object {
        private const val SYMBOL = "icon:"

        fun of(text: String?): CategoryMark = when {
            text.isNullOrBlank() -> CategoryMark()
            text.startsWith(SYMBOL) -> text.removePrefix(SYMBOL).split(':').let { CategoryMark(symbol = it[0], color = it.getOrNull(1)) }
            else -> CategoryMark(emoji = text)
        }
    }
}
