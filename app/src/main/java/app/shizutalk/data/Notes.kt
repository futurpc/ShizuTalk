package app.shizutalk.data

object Notes {
    private val spaces = Regex("[^\\S\\n]+")
    private val aroundBreaks = Regex(" ?\\n ?")
    private val emptyLines = Regex("\\n{3,}")

    fun tidy(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n').replace(spaces, " ").replace(aroundBreaks, "\n").replace(emptyLines, "\n\n").trim()

    fun oneLine(text: String): String = text.trim().replace(Regex("\\s+"), " ")
}
