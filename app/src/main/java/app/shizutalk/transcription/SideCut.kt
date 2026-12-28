package app.shizutalk.transcription

internal object SideCut {
    private const val FRAME_MS = 10L

    fun frames(ms: Long): Int = (ms / FRAME_MS).toInt()

    fun mutedFrom(leaked: BooleanArray, cut: Int, frames: Int): BooleanArray =
        BooleanArray(frames) { f -> f >= cut || leaked.getOrElse(f) { false } }

    fun mutedBefore(cut: Int, frames: Int): BooleanArray = BooleanArray(frames) { it < cut }
}
