package app.shizutalk.debug

import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import app.shizutalk.data.Transcript
import java.io.File

internal object TestTranscript {
    class Meta(val language: String, val them: String)

    fun read(file: File, language: String): Transcript {
        val segments = file.readLines().filter { it.isNotBlank() }.mapIndexed { i, line ->
            val (who, text) = line.split(":", limit = 2).let { if (it.size == 2) it[0].trim() to it[1].trim() else "" to line }
            val speaker = when (who.lowercase()) {
                "me" -> Speaker.ME
                "" -> Speaker.UNKNOWN
                else -> Speaker.THEM
            }
            Segment(i * 5000L, i * 5000L + 4000, speaker, text)
        }
        return Transcript("test", language, segments, System.currentTimeMillis())
    }

    fun meta(file: File): Meta {
        val sidecar = File(file.parentFile, file.nameWithoutExtension + ".meta")
        val values = if (sidecar.isFile) {
            sidecar.readLines().mapNotNull { line ->
                line.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() }
            }.toMap()
        } else {
            emptyMap()
        }
        val name = file.nameWithoutExtension
        val language = values["language"] ?: when {
            name.endsWith("_he") || name.contains("_he_") -> "he"
            else -> "en"
        }
        return Meta(language, values["them"] ?: "Caller")
    }
}
