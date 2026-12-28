package app.shizutalk.transcription

import android.media.MediaCodec

object Resume {
    const val DECODE_RETRIES = 2
    private val JOB_WAITS_MS = longArrayOf(3_000L, 10_000L)

    @JvmStatic
    fun skip(emitted: Long, seen: Long, frames: Int): Int = (emitted - seen).coerceIn(0L, frames.toLong()).toInt()

    @JvmStatic
    fun again(attempt: Int): Boolean = attempt < DECODE_RETRIES

    @JvmStatic
    fun pauseMs(attempt: Int): Long = 250L * (attempt + 1)

    fun unreadable(t: Throwable): Boolean = generateSequence(t) { it.cause }.take(8).any { it is UnreadableAudio || it is MediaCodec.CodecException }

    fun jobWaitMs(failures: Int, t: Throwable): Long? = if (unreadable(t) && failures in 1..JOB_WAITS_MS.size) JOB_WAITS_MS[failures - 1] else null
}
