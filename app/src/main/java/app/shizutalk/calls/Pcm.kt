package app.shizutalk.calls

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder

object Pcm {
    private const val PREROLL_US = 80_000L
    private const val STALL_MS = 15_000L

    fun decode(
        file: File,
        startMs: Long = 0,
        endMs: Long = Long.MAX_VALUE,
        onFormat: (rate: Int, channels: Int) -> Unit,
        onProgress: ((Float) -> Unit)? = null,
        onPcm: (pcm: ShortArray, frames: Int) -> Boolean,
    ): Boolean {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val startUs = startMs * 1000
            val endUs = if (endMs >= Long.MAX_VALUE / 1000) Long.MAX_VALUE else endMs * 1000
            val spanUs = (if (endUs == Long.MAX_VALUE) format.getLongOr(MediaFormat.KEY_DURATION, 0L) else endUs) - startUs
            if (startUs > 0) extractor.seekTo((startUs - PREROLL_US).coerceAtLeast(0), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            val info = MediaCodec.BufferInfo()
            var rate = 0
            var channels = 0
            var pcm = ShortArray(0)
            var inputDone = false
            var decoded = false
            var moved = System.nanoTime()
            while (true) {
                if ((System.nanoTime() - moved) / 1_000_000 > STALL_MS) return false
                while (!inputDone) {
                    val i = c.dequeueInputBuffer(0)
                    if (i < 0) break
                    moved = System.nanoTime()
                    val size = extractor.readSampleData(c.getInputBuffer(i)!!, 0)
                    if (size < 0 || extractor.sampleTime > endUs) {
                        c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                val o = c.dequeueOutputBuffer(info, 2_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && rate == 0) {
                    rate = c.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = c.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    onFormat(rate, channels)
                } else if (o >= 0) {
                    moved = System.nanoTime()
                    if (rate == 0) {
                        rate = c.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = c.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        onFormat(rate, channels)
                    }
                    val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (info.size > 0) {
                        val buf = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val frames = info.size / 2 / channels
                        val pts = info.presentationTimeUs
                        val skip = if (pts < startUs) ((startUs - pts) * rate / 1_000_000).toInt().coerceAtMost(frames) else 0
                        val room = if (endUs == Long.MAX_VALUE) frames else ((endUs - pts) * rate / 1_000_000).toInt().coerceIn(0, frames)
                        val take = room - skip
                        if (take > 0) {
                            if (pcm.size < take * channels) pcm = ShortArray(take * channels)
                            val shorts = buf.asShortBuffer()
                            shorts.position(skip * channels)
                            shorts.get(pcm, 0, take * channels)
                            decoded = true
                            if (!onPcm(pcm, take)) {
                                c.releaseOutputBuffer(o, false)
                                return false
                            }
                        }
                        if (spanUs > 0) onProgress?.invoke(((pts - startUs).toFloat() / spanUs).coerceIn(0f, 1f))
                        if (endUs != Long.MAX_VALUE && pts + frames * 1_000_000L / rate >= endUs) {
                            c.releaseOutputBuffer(o, false)
                            return decoded
                        }
                    }
                    c.releaseOutputBuffer(o, false)
                    if (end) return decoded
                }
            }
        } catch (t: Throwable) {
            return false
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun MediaFormat.getLongOr(key: String, default: Long): Long = if (containsKey(key)) getLong(key) else default
}
