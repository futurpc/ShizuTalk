package app.shizutalk.shell

object AudioQuality {
    const val OPUS = "opus"
    const val AAC = "aac"
    const val MP3 = "mp3"
    const val SMALL = 0
    const val STANDARD = 1
    const val HIGH = 2

    val FORMATS = listOf(OPUS, AAC, MP3)

    fun bitrate(codec: String, channels: Int, quality: Int): Int {
        val q = quality.coerceIn(SMALL, HIGH)
        val stereo = channels == 2
        val table = when (codec) {
            AAC -> if (stereo) intArrayOf(48_000, 96_000, 160_000) else intArrayOf(32_000, 64_000, 96_000)
            MP3 -> if (stereo) intArrayOf(64_000, 96_000, 128_000) else intArrayOf(32_000, 48_000, 64_000)
            else -> if (stereo) intArrayOf(24_000, 48_000, 96_000) else intArrayOf(16_000, 32_000, 64_000)
        }
        return table[q]
    }

    fun mbPerHour(codec: String, channels: Int, quality: Int): Int =
        Math.round(bitrate(codec, channels, quality) * 3600.0 / 8 / 1_000_000).toInt()

    fun preference(format: String?): List<String> = if (format == AAC) listOf(AAC, OPUS) else listOf(OPUS, AAC)

    fun normalize(format: String?): String = if (format in FORMATS) format!! else OPUS

    fun captureFormat(format: String): String = if (format == MP3) OPUS else format

    fun captureQuality(format: String, quality: Int): Int = if (format == MP3) HIGH else quality

    fun extension(format: String?): String = when (format) {
        AAC -> "m4a"
        MP3 -> "mp3"
        else -> "ogg"
    }

    fun ofExtension(ext: String): String = when (ext.lowercase()) {
        "m4a", "mp4", "aac" -> AAC
        "mp3" -> MP3
        else -> OPUS
    }

    fun mime(ext: String): String = when (ext.lowercase()) {
        "m4a", "mp4" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        else -> "audio/ogg"
    }
}
