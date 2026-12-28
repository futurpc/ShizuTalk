package app.shizutalk.calls

import app.shizutalk.shell.AudioQuality
import app.shizutalk.shell.AudioWriter
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil

interface AudioSink {
    fun write(pcm: ShortArray, frames: Int)
    fun finish(): Boolean
}

object Encode {
    private const val PAIR = 0.7071f
    private val OPUS_RATES = setOf(8_000, 12_000, 16_000, 24_000, 48_000)

    fun sink(out: FileOutputStream, rate: Int, channels: Int, format: String, quality: Int, mix: Boolean = false): AudioSink {
        val outChannels = if (channels > 2 || mix) 1 else channels
        val base = when (format) {
            AudioQuality.MP3 -> Mp3Sink(Mp3Encoder(out, rate, outChannels, AudioQuality.bitrate(AudioQuality.MP3, outChannels, quality)))
            else -> {
                val target = if (format == AudioQuality.OPUS && rate !in OPUS_RATES) 48_000 else rate
                val writer = WriterSink(AudioWriter(out.fd, target, outChannels, format, quality), format)
                if (target != rate) Resampling(writer, rate, target, outChannels) else writer
            }
        }
        return if (outChannels != channels) Downmix(base, channels) else base
    }

    fun file(
        src: File,
        dst: File,
        format: String,
        quality: Int,
        mix: Boolean = false,
        onProgress: ((Float) -> Unit)? = null,
        expectedMs: Long? = null,
        slack: Double = 0.01,
    ): Boolean {
        val ok = runCatching {
            FileOutputStream(dst).use { out ->
                var sink: AudioSink? = null
                var rate = 0
                var frames = 0L
                var finished = false
                val decoded = try {
                    Pcm.decode(
                        src,
                        onFormat = { r, channels ->
                            rate = r
                            sink = sink(out, r, channels, format, quality, mix)
                        },
                        onProgress = onProgress,
                    ) { pcm, n ->
                        sink?.write(pcm, n)
                        frames += n
                        sink != null
                    }
                } finally {
                    finished = sink?.finish() == true
                }
                val decodedMs = if (rate > 0) frames * 1000 / rate else 0L
                decoded && finished && (expectedMs == null || Formats.plausible(decodedMs, expectedMs, slack))
            }
        }.getOrDefault(false)
        if (!ok) dst.delete()
        return ok
    }

    private class WriterSink(private val writer: AudioWriter, private val format: String) : AudioSink {
        override fun write(pcm: ShortArray, frames: Int) = writer.write(pcm, frames)

        override fun finish(): Boolean {
            runCatching { writer.finish() }
            return writer.codec == format && writer.durationMs > 0
        }
    }

    private class Mp3Sink(private val encoder: Mp3Encoder) : AudioSink {
        override fun write(pcm: ShortArray, frames: Int) {
            try {
                encoder.write(pcm, frames)
            } catch (t: Throwable) {
                encoder.close()
                throw t
            }
        }

        override fun finish(): Boolean = try {
            encoder.finish()
            encoder.frames > 0
        } catch (t: Throwable) {
            false
        } finally {
            encoder.close()
        }
    }

    class Downmix(private val next: AudioSink, private val channels: Int) : AudioSink {
        private var buffer = ShortArray(0)

        override fun write(pcm: ShortArray, frames: Int) {
            if (buffer.size < frames) buffer = ShortArray(frames)
            for (f in 0 until frames) {
                var sum = 0
                for (c in 0 until channels) sum += pcm[f * channels + c]
                val mixed = if (channels == 2) sum * PAIR else sum.toFloat() / channels
                buffer[f] = mixed.coerceIn(-32768f, 32767f).toInt().toShort()
            }
            next.write(buffer, frames)
        }

        override fun finish(): Boolean = next.finish()
    }

    class Resampling(private val next: AudioSink, from: Int, to: Int, private val channels: Int) : AudioSink {
        private val step = from.toDouble() / to
        private var pos = 0.0
        private val last = ShortArray(channels)
        private var hasLast = false
        private var buffer = ShortArray(0)

        override fun write(pcm: ShortArray, frames: Int) {
            if (frames <= 0) return
            val room = ceil(frames / step).toInt() + 2
            if (buffer.size < room * channels) buffer = ShortArray(room * channels)
            var n = 0
            if (!hasLast && pos < 0) pos = 0.0
            while (pos < frames - 1) {
                val i = Math.floor(pos).toInt()
                val frac = pos - i
                for (c in 0 until channels) {
                    val a = if (i < 0) last[c].toInt() else pcm[i * channels + c].toInt()
                    val b = pcm[(i + 1) * channels + c].toInt()
                    buffer[n * channels + c] = (a + (b - a) * frac).toInt().toShort()
                }
                n++
                pos += step
            }
            for (c in 0 until channels) last[c] = pcm[(frames - 1) * channels + c]
            hasLast = true
            pos -= frames
            if (n > 0) next.write(buffer, n)
        }

        override fun finish(): Boolean = next.finish()
    }
}
