package app.shizutalk.calls

import android.content.Context
import android.net.Uri
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Copies
import app.shizutalk.data.FolderMoves
import app.shizutalk.data.Recordings
import app.shizutalk.data.ShareCache
import app.shizutalk.shell.AudioQuality
import java.io.File

object Formats {
    fun of(record: CallRecord): String = AudioQuality.ofExtension(Recordings.extension(record))

    fun convert(context: Context, id: String, format: String, quality: Int, onProgress: ((Float) -> Unit)? = null): Boolean =
        FolderMoves.exclusive { convertLocked(context, id, format, quality, onProgress) }

    fun plausible(lengthMs: Long?, expectedMs: Long, slack: Double = 0.01): Boolean =
        lengthMs != null && lengthMs > 0 && (expectedMs <= 2_000 || lengthMs >= expectedMs - maxOf((expectedMs * slack).toLong(), 250L))

    private fun convertLocked(context: Context, id: String, format: String, quality: Int, onProgress: ((Float) -> Unit)?): Boolean {
        val call = CallStore.get(id) ?: return false
        if (call.inProgress || call.audioDeleted) return false
        if (of(call) == format) return true
        val ext = AudioQuality.extension(format)
        val local = Recordings.local(context, call) ?: return false
        val tmp = File(CallStore.audio(call).parentFile, "${call.id}.convert.$ext")
        try {
            if (!Encode.file(local.file, tmp, format, quality, onProgress = onProgress, expectedMs = call.durationMs)) return false
        } finally {
            local.release()
        }
        if (!plausible(AudioTrim.durationMs(tmp), call.durationMs)) {
            tmp.delete()
            return false
        }
        val newName = "${call.id}.$ext"
        if (call.audioUri == null) {
            val old = CallStore.audio(call)
            val target = CallStore.newAudioFile(call.id, ext)
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return false
            }
            val saved = CallStore.update(id) {
                if (it.audioFile == call.audioFile && it.audioUri == null) it.copy(audioFile = newName, codec = format) else it
            }
            if (saved?.audioFile != newName) {
                target.delete()
                return false
            }
            if (old.path != target.path) old.delete()
            ShareCache.remove(context, id)
            return true
        }
        val oldName = Recordings.displayName(context, Uri.parse(call.audioUri)) ?: Copies.fileName(call)
        val name = Copies.withoutCopySuffix(oldName.substringBeforeLast('.', oldName)) + "." + ext
        val replacement = Recordings.replaceAs(context, call, tmp, name, AudioQuality.mime(ext))
        tmp.delete()
        if (replacement == null) return false
        val saved = CallStore.update(id) {
            if (it.audioUri == call.audioUri) it.copy(audioUri = replacement.uri, audioFile = newName, codec = format) else it
        }
        if (saved?.audioUri != replacement.uri) {
            Recordings.delete(context, replacement.uri)
            return false
        }
        val final = Recordings.retire(context, replacement)
        if (final != replacement.uri) CallStore.update(id) { if (it.audioUri == replacement.uri) it.copy(audioUri = final) else it }
        ShareCache.remove(context, id)
        return true
    }
}
