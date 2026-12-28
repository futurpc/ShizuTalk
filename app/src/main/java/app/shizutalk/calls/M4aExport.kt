package app.shizutalk.calls

import app.shizutalk.shell.AudioQuality
import app.shizutalk.shell.AudioWriter
import java.io.File
import java.io.FileOutputStream

object M4aExport {
    private const val MIX = 0.7071f

    fun export(src: File, dst: File, startMs: Long = 0, endMs: Long = Long.MAX_VALUE, mix: Boolean, onProgress: ((Float) -> Unit)? = null): Boolean {
        var writer: AudioWriter? = null
        var mixing = false
        var outChannels = 1
        var batch = ShortArray(0)
        var filled = 0
        fun flush() {
            if (filled > 0) writer?.write(batch, filled)
            filled = 0
        }
        val ok = FileOutputStream(dst).use { out ->
            val decoded = Pcm.decode(
                src, startMs, endMs,
                onFormat = { rate, channels ->
                    mixing = mix && channels == 2
                    outChannels = if (mixing) 1 else channels
                    batch = ShortArray(rate / 2 * outChannels)
                    writer = AudioWriter(out.fd, rate, outChannels, AudioQuality.AAC, AudioQuality.HIGH)
                },
                onProgress = onProgress,
            ) { pcm, frames ->
                if (writer?.codec != AudioQuality.AAC) return@decode false
                var i = 0
                while (i < frames) {
                    val room = batch.size / outChannels - filled
                    val n = minOf(room, frames - i)
                    if (mixing) {
                        for (k in 0 until n) {
                            val f = i + k
                            batch[filled + k] = ((pcm[2 * f] + pcm[2 * f + 1]) * MIX).coerceIn(-32768f, 32767f).toInt().toShort()
                        }
                    } else {
                        System.arraycopy(pcm, i * outChannels, batch, filled * outChannels, n * outChannels)
                    }
                    filled += n
                    i += n
                    if (filled * outChannels == batch.size) flush()
                }
                true
            }
            if (decoded) flush()
            val w = writer
            if (w != null) runCatching { w.finish() }
            decoded && w?.codec == AudioQuality.AAC && w.durationMs > 0
        }
        if (!ok) dst.delete()
        return ok
    }
}
