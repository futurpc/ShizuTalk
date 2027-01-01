package app.shizutalk.server

import kotlinx.serialization.Serializable
import java.net.URI

@Serializable
data class ServerFile(val id: String, val name: String, val text: String, val modified: Long)

@Serializable
data class ServerFiles(val files: List<ServerFile>)

object ServerText {
    const val MOST_FILES = 40
    const val MOST_CHARS = 250_000
    const val MOST_TEXT = 400_000
    private val KEY = Regex("[\\w-]{40,100}")

    fun address(typed: String): String? {
        val text = typed.trim().trimEnd('/')
        val full = if ("://" in text) text else "https://$text"
        val uri = runCatching { URI(full) }.getOrNull() ?: return null
        val host = uri.host?.takeIf { '.' in it } ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null) return null
        return "https://" + host.lowercase() + if (uri.port > 0) ":${uri.port}" else ""
    }

    fun key(typed: String): String? = typed.trim().takeIf(KEY::matches)

    fun batches(files: List<ServerFile>): List<List<ServerFile>> {
        val out = ArrayList<List<ServerFile>>()
        var current = ArrayList<ServerFile>()
        var size = 0
        for (file in files) {
            if (current.isNotEmpty() && (current.size == MOST_FILES || size + file.text.length > MOST_CHARS)) {
                out += current
                current = ArrayList()
                size = 0
            }
            current += file
            size += file.text.length
        }
        if (current.isNotEmpty()) out += current
        return out
    }

    fun retry(code: Int): Boolean = code == 408 || code == 429 || code >= 500
}
