package app.shizutalk.data

import android.net.Uri
import androidx.core.content.FileProvider
import app.shizutalk.shell.AudioQuality

class AudioFiles : FileProvider() {
    override fun getType(uri: Uri): String? = audioType(uri.lastPathSegment.orEmpty()) ?: super.getType(uri)

    companion object {
        private val AUDIO = setOf("ogg", "opus", "m4a", "mp4", "mp3")

        fun audioType(name: String): String? =
            name.substringAfterLast('.', "").lowercase().takeIf { it in AUDIO }?.let(AudioQuality::mime)
    }
}
