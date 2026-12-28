package app.shizutalk.transcription

import android.content.Context
import java.io.File

internal object Hotwords {
    private const val VOCAB_ASSET = "speech/he-zipformer.bpe.vocab"
    private const val MAX_WORDS = 4
    private val space = Regex("\\s+")

    fun forCall(context: Context, root: File, pack: SpeechPack, name: String?): String {
        if (name.isNullOrBlank()) return ""
        val model = pack.active(root)
        if (model.engine == SpeechModel.Engine.TINYASR) return name.trim()
        if (model != SpeechModel.ZIPFORMER_HE) return ""
        val vocab = vocab(context, model.dir(root)) ?: return ""
        return words(name, letters(vocab), Character.UnicodeScript.HEBREW)
    }

    fun words(name: String, letters: Set<Int>, script: Character.UnicodeScript): String =
        name.split(space).asSequence()
            .map { w -> w.trim { !Character.isLetter(it) } }
            .filter { w -> w.codePointCount(0, w.length) >= 2 && w.codePoints().allMatch { Character.UnicodeScript.of(it) == script && Character.isLetter(it) && it in letters } }
            .distinct()
            .take(MAX_WORDS)
            .joinToString("/")

    fun letters(vocab: File): Set<Int> {
        val out = HashSet<Int>()
        vocab.forEachLine { line ->
            val piece = line.substringBefore('\t')
            if (!piece.startsWith("<")) piece.codePoints().forEach { out.add(it) }
        }
        return out
    }

    fun vocab(context: Context, dir: File): File? {
        if (!dir.isDirectory) return null
        val f = File(dir, "bpe.vocab")
        if (f.isFile && f.length() > 0) return f
        return try {
            val tmp = File(dir, "bpe.vocab.part")
            context.assets.open(VOCAB_ASSET).use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (tmp.renameTo(f)) f else null
        } catch (e: java.io.IOException) {
            null
        }
    }
}
