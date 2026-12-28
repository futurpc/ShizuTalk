package app.shizutalk.calls

import app.shizutalk.data.Direction

object RingTrim {
    const val MARGIN_MS = 1_500L
    const val MIN_MS = 3_000L

    fun leadMs(direction: Direction, audioMs: Long, talkSec: Long): Long {
        if (direction != Direction.OUTGOING || talkSec <= 0 || audioMs <= 0) return 0
        val lead = audioMs - talkSec * 1000 - MARGIN_MS
        return if (lead >= MIN_MS && lead < audioMs - 1000) lead else 0
    }

    fun shift(atMs: Long, leadMs: Long): Long = if (atMs < 0) atMs else (atMs - leadMs).coerceAtLeast(0)
}
