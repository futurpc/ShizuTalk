package app.shizutalk.shell

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioWriter(
    fd: FileDescriptor,
    private val rate: Int,
    private val channels: Int,
    format: String? = AudioQuality.OPUS,
    private val quality: Int = AudioQuality.STANDARD,
) {
    val codec: String
    val bitRate: Int
    private val encoder: MediaCodec
    private val muxer: MediaMuxer
    private var track = -1
    private var muxing = false
    private var framesIn = 0L
    private var ended = false
    private val info = MediaCodec.BufferInfo()

    init {
        var made: Pair<String, MediaCodec>? = null
        var failure: Exception? = null
        for (name in AudioQuality.preference(format)) {
            try {
                made = name to create(name)
                break
            } catch (e: Exception) {
                failure = e
            }
        }
        val (name, c) = made ?: throw failure ?: IllegalStateException("No audio encoder")
        encoder = c
        codec = name
        bitRate = AudioQuality.bitrate(name, channels, quality)
        muxer = MediaMuxer(fd, if (name == AudioQuality.AAC) MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4 else MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
        encoder.start()
    }

    private fun create(name: String): MediaCodec {
        val mime = if (name == AudioQuality.AAC) MediaFormat.MIMETYPE_AUDIO_AAC else MediaFormat.MIMETYPE_AUDIO_OPUS
        val c = MediaCodec.createEncoderByType(mime)
        try {
            val f = MediaFormat.createAudioFormat(mime, rate, channels)
            if (name == AudioQuality.AAC) f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            f.setInteger(MediaFormat.KEY_BIT_RATE, AudioQuality.bitrate(name, channels, quality))
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            return c
        } catch (e: Exception) {
            c.release()
            throw e
        }
    }

    fun write(pcm: ShortArray, frames: Int) {
        var offset = 0
        val total = frames * channels
        while (offset < total) {
            val index = encoder.dequeueInputBuffer(10_000)
            if (index >= 0) {
                val buf = encoder.getInputBuffer(index)!!
                buf.clear()
                buf.order(ByteOrder.nativeOrder())
                val n = minOf(total - offset, buf.capacity() / 2)
                buf.asShortBuffer().put(pcm, offset, n)
                val pts = framesIn * 1_000_000L / rate
                encoder.queueInputBuffer(index, 0, n * 2, pts, 0)
                framesIn += n / channels
                offset += n
            }
            drain(false)
        }
    }

    fun finish() {
        try {
            var queued = false
            while (!queued) {
                val index = encoder.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    encoder.queueInputBuffer(index, 0, 0, framesIn * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    queued = true
                }
                drain(false)
            }
            drain(true)
        } finally {
            try {
                encoder.stop()
            } catch (_: IllegalStateException) {
            }
            encoder.release()
            if (muxing) {
                try {
                    muxer.stop()
                } catch (_: IllegalStateException) {
                }
            }
            muxer.release()
        }
    }

    val durationMs: Long get() = framesIn * 1000L / rate

    private fun drain(untilEnd: Boolean) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (!ended) {
            val index = encoder.dequeueOutputBuffer(info, if (untilEnd) 10_000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEnd || System.nanoTime() > deadline) return
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    muxing = true
                }
                index >= 0 -> {
                    val buf: ByteBuffer = encoder.getOutputBuffer(index)!!
                    val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (muxing && info.size > 0 && !config) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                    }
                    encoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) ended = true
                }
            }
        }
    }
}
