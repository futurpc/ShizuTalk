package app.shizutalk.calls

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

object AudioTrim {
    fun dropStart(file: File, fromMs: Long): Boolean {
        if (fromMs <= 0 || !file.isFile) return false
        val tmp = File(file.parentFile, file.name + ".trim")
        if (!copy(file, tmp, listOf(fromMs to Long.MAX_VALUE)) || !tmp.renameTo(file)) {
            tmp.delete()
            return false
        }
        return true
    }

    fun copy(src: File, dst: File, rangesMs: List<Pair<Long, Long>>): Boolean {
        val ranges = rangesMs.filter { it.second > it.first }.sortedBy { it.first }.map { toUs(it.first) to toUs(it.second) }
        if (ranges.isEmpty() || !src.isFile) return false
        if (src.extension.equals("mp3", ignoreCase = true)) return copyFrames(src, dst, ranges)
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            extractor.setDataSource(src.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val kind = if (src.name.endsWith(".m4a")) MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4 else MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
            val m = MediaMuxer(dst.path, kind)
            muxer = m
            val out = m.addTrack(format)
            m.start()
            started = true
            extractor.seekTo(ranges.first().first, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 256 * 1024
            val buffer = ByteBuffer.allocate(size.coerceAtLeast(64 * 1024))
            val info = MediaCodec.BufferInfo()
            var range = 0
            var offsetUs = 0L
            var written = 0
            while (true) {
                val n = extractor.readSampleData(buffer, 0)
                if (n < 0) break
                val t = extractor.sampleTime
                while (range < ranges.size && t >= ranges[range].second) {
                    offsetUs += ranges[range].second - ranges[range].first
                    range++
                }
                if (range == ranges.size) break
                val (start, _) = ranges[range]
                if (t >= start) {
                    val sync = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                    info.set(0, n, t - start + offsetUs, if (sync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    m.writeSampleData(out, buffer, info)
                    written++
                }
                extractor.advance()
            }
            m.stop()
            started = false
            m.release()
            muxer = null
            if (written == 0) {
                dst.delete()
                return false
            }
            return true
        } catch (t: Throwable) {
            dst.delete()
            return false
        } finally {
            extractor.release()
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun copyFrames(src: File, dst: File, ranges: List<Pair<Long, Long>>): Boolean {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(src.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false
            extractor.selectTrack(track)
            extractor.seekTo(ranges.first().first, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val buffer = ByteBuffer.allocate(64 * 1024)
            var range = 0
            var written = 0
            FileOutputStream(dst).use { out ->
                while (true) {
                    val n = extractor.readSampleData(buffer, 0)
                    if (n < 0) break
                    val t = extractor.sampleTime
                    while (range < ranges.size && t >= ranges[range].second) range++
                    if (range == ranges.size) break
                    if (t >= ranges[range].first) {
                        out.write(buffer.array(), buffer.arrayOffset(), n)
                        written++
                    }
                    extractor.advance()
                }
            }
            if (written == 0) {
                dst.delete()
                return false
            }
            return true
        } catch (t: Throwable) {
            dst.delete()
            return false
        } finally {
            extractor.release()
        }
    }

    fun durationMs(file: File): Long? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.path)
            (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
                .firstOrNull { it.containsKey(MediaFormat.KEY_DURATION) }?.getLong(MediaFormat.KEY_DURATION)?.div(1000)
        } catch (t: Throwable) {
            null
        } finally {
            extractor.release()
        }
    }

    private fun toUs(ms: Long): Long = if (ms >= Long.MAX_VALUE / 1000) Long.MAX_VALUE else ms * 1000
}
