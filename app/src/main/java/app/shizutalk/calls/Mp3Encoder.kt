package app.shizutalk.calls

import java.io.Closeable
import java.io.OutputStream

class Mp3Encoder(private val out: OutputStream, rate: Int, private val channels: Int, bitRate: Int) : Closeable {
    private var handle = synchronized(Mp3Encoder::class.java) { nativeOpen(rate, channels, bitRate / 1000) }
    var frames = 0L
        private set

    init {
        check(handle != 0L) { "MP3 encoder could not start" }
    }

    fun write(pcm: ShortArray, frames: Int) {
        check(handle != 0L) { "MP3 encoder is closed" }
        val bytes = nativeEncode(handle, pcm, frames, channels) ?: error("MP3 encoding failed")
        out.write(bytes)
        this.frames += frames
    }

    fun finish() {
        check(handle != 0L) { "MP3 encoder is closed" }
        val bytes = nativeFlush(handle) ?: error("MP3 encoding failed")
        out.write(bytes)
        out.flush()
    }

    override fun close() {
        if (handle != 0L) {
            val h = handle
            handle = 0L
            synchronized(Mp3Encoder::class.java) { nativeClose(h) }
        }
    }

    companion object {
        init {
            System.loadLibrary("shizutalk_mp3")
        }

        @JvmStatic private external fun nativeOpen(rate: Int, channels: Int, kbps: Int): Long
        @JvmStatic private external fun nativeEncode(handle: Long, pcm: ShortArray, frames: Int, channels: Int): ByteArray?
        @JvmStatic private external fun nativeFlush(handle: Long): ByteArray?
        @JvmStatic private external fun nativeClose(handle: Long)
    }
}
