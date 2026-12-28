package app.shizutalk.calls

import android.content.Context
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Cuts
import app.shizutalk.data.FolderMoves
import app.shizutalk.data.JobState
import app.shizutalk.data.Recordings
import app.shizutalk.data.ShareCache
import app.shizutalk.data.ShareNames
import java.io.File

object CallEdits {
    private const val CLIP_PREROLL_MS = 80L
    private const val KEEP_CLIPS_MS = 24 * 60 * 60 * 1000L
    private const val OGG = "ogg"

    fun clip(context: Context, call: CallRecord, startMs: Long, endMs: Long, asM4a: Boolean, onProgress: ((Float) -> Unit)? = null): File? {
        val local = Recordings.local(context, call) ?: return null
        try {
            val src = local.file
            val ext = if (asM4a) "m4a" else Recordings.extension(call)
            val out = File(clipsDir(context), "${ShareNames.base(call)} ${stamp(startMs)}-${stamp(endMs)}.$ext")
            val ok = if (asM4a) {
                M4aExport.export(src, out, startMs, endMs, mix = call.channels == 2, onProgress = onProgress)
            } else {
                AudioTrim.copy(src, out, listOf((startMs - CLIP_PREROLL_MS).coerceAtLeast(0) to endMs))
                    .also { if (it && call.channels == 2 && ext == OGG) OggOpus.toMono(out) }
            }
            return out.takeIf { ok }
        } finally {
            local.release()
        }
    }

    fun m4a(context: Context, call: CallRecord, mix: Boolean, onProgress: ((Float) -> Unit)? = null): File? {
        val size = Recordings.size(context, call).takeIf { it > 0 } ?: return null
        val variant = if (mix) ShareCache.M4A_MIX else ShareCache.M4A_SIDES
        val name = "${ShareNames.base(call)}.m4a"
        return ShareCache.get(context, call, variant, name, ShareCache.key(call, size, variant, name, null)) { out ->
            val local = Recordings.local(context, call) ?: return@get false
            try {
                M4aExport.export(local.file, out, mix = mix, onProgress = onProgress)
            } finally {
                local.release()
            }
        }
    }

    fun forSharing(context: Context, call: CallRecord, quality: Int, onProgress: ((Float) -> Unit)? = null): File? {
        val size = Recordings.size(context, call).takeIf { it > 0 } ?: return null
        val ext = Recordings.extension(call)
        val mix = call.channels == 2
        val name = "${ShareNames.base(call)}.$ext"
        val key = ShareCache.key(call, size, ShareCache.FULL, name, shareQuality(call.channels, ext, quality))
        return ShareCache.get(context, call, ShareCache.FULL, name, key) { out ->
            when {
                !mix -> Recordings.copyTo(context, call, out)
                ext == OGG && Recordings.copyTo(context, call, out) && OggOpus.toMono(out) -> true
                else -> mixed(context, call, out, quality, onProgress)
            }
        }
    }

    internal fun shareQuality(channels: Int, ext: String, quality: Int): Int? = quality.takeIf { channels == 2 && ext != OGG }

    private fun mixed(context: Context, call: CallRecord, out: File, quality: Int, onProgress: ((Float) -> Unit)?): Boolean {
        val local = Recordings.local(context, call) ?: return false
        try {
            return Encode.file(local.file, out, Formats.of(call), quality, mix = true, onProgress = onProgress)
        } finally {
            local.release()
        }
    }

    fun trim(context: Context, id: String, startMs: Long, endMs: Long, keep: Boolean, now: Long = System.currentTimeMillis()): Boolean =
        FolderMoves.exclusive { trimLocked(context, id, startMs, endMs, keep, now) }

    private fun trimLocked(context: Context, id: String, startMs: Long, endMs: Long, keep: Boolean, now: Long): Boolean {
        val call = CallStore.get(id) ?: return false
        if (call.audioDeleted) return false
        val local = Recordings.local(context, call) ?: return false
        val src = local.file
        val tmp = File(if (local.temp) src.parentFile else CallStore.audio(call).parentFile, src.name + ".edit")
        val ranges = if (keep) Cuts.keepRanges(startMs, endMs) else Cuts.removeRanges(startMs, endMs)
        try {
            if (!AudioTrim.copy(src, tmp, ranges)) return false
        } finally {
            local.release()
        }
        val expected = if (keep) endMs - startMs else call.durationMs - (endMs - startMs)
        val duration = AudioTrim.durationMs(tmp)?.takeIf { it > 0 } ?: expected.coerceAtLeast(0)
        var replacement: Recordings.Replacement? = null
        if (call.audioUri != null) {
            replacement = Recordings.replace(context, call, tmp)
            tmp.delete()
            if (replacement == null) return false
        } else if (!tmp.renameTo(src)) {
            tmp.delete()
            return false
        }
        val saved = CallStore.update(id) {
            it.copy(
                audioUri = replacement?.uri ?: it.audioUri,
                durationMs = duration,
                fellBackAtMs = if (keep) Cuts.keepFallback(it.fellBackAtMs, startMs, endMs) else Cuts.removeFallback(it.fellBackAtMs, startMs, endMs),
                summary = if (keep) it.summary else null,
                summaryState = if (keep) it.summaryState else JobState.NONE,
                summaryError = if (keep) it.summaryError else null,
                headline = if (keep || it.headlineEdited) it.headline else null,
            )
        }
        if (replacement != null) {
            if (saved?.audioUri != replacement.uri) {
                Recordings.delete(context, replacement.uri)
                return false
            }
            val final = Recordings.retire(context, replacement)
            if (final != replacement.uri) CallStore.update(id) { if (it.audioUri == replacement.uri) it.copy(audioUri = final) else it }
        }
        ShareCache.remove(context, id)
        CallStore.transcript(id)?.let { t ->
            val segments = if (keep) Cuts.keepSegments(t.segments, startMs, endMs) else Cuts.removeSegments(t.segments, startMs, endMs)
            CallStore.saveTranscript(id, t.copy(segments = segments, edited = true, editedAt = now))
        }
        return true
    }

    private fun clipsDir(context: Context): File {
        val dir = File(context.cacheDir, "clips").apply { mkdirs() }
        val old = System.currentTimeMillis() - KEEP_CLIPS_MS
        dir.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
        return dir
    }

    private fun stamp(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "${s / 3600}h${s % 3600 / 60}m${s % 60}s" else "${s / 60}m${s % 60}s"
    }
}
