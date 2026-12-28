package app.shizutalk.search

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class IndexStamp(val transcriptAt: Long, val titleHash: Long, val complete: Boolean) {
    fun covers(transcriptAt: Long, titleHash: Long): Boolean =
        complete && this.transcriptAt == transcriptAt && this.titleHash == titleHash
}

class CallVectors(val hashes: LongArray, val data: ByteArray, val dimensions: Int) {
    val size: Int get() = hashes.size

    private val lengths = FloatArray(hashes.size) { i ->
        var sum = 0L
        for (j in i * dimensions until (i + 1) * dimensions) sum += data[j] * data[j]
        sqrt(sum.toDouble()).toFloat()
    }

    fun indexOf(hash: Long): Int = hashes.indexOf(hash)

    fun score(i: Int, query: FloatArray): Float {
        val from = i * dimensions
        var sum = 0f
        for (j in 0 until dimensions) sum += query[j] * data[from + j]
        return if (lengths[i] > 0f) sum / lengths[i] else -1f
    }

    companion object {
        fun compress(vector: FloatArray): ByteArray {
            val top = vector.maxOf { abs(it) }
            if (top <= 0f) return ByteArray(vector.size)
            return ByteArray(vector.size) { (vector[it] / top * 127f).roundToInt().toByte() }
        }

        fun of(parts: List<Pair<Long, ByteArray>>, dimensions: Int): CallVectors {
            val data = ByteArray(parts.size * dimensions)
            parts.forEachIndexed { i, (_, bytes) -> bytes.copyInto(data, i * dimensions) }
            return CallVectors(LongArray(parts.size) { parts[it].first }, data, dimensions)
        }
    }
}

object VectorFile {
    private const val MAGIC = 0x53545631
    private const val MOST = 100_000

    fun write(out: OutputStream, stamp: IndexStamp, vectors: CallVectors) = DataOutputStream(out).run {
        writeInt(MAGIC)
        writeInt(vectors.dimensions)
        writeLong(stamp.transcriptAt)
        writeLong(stamp.titleHash)
        writeBoolean(stamp.complete)
        writeInt(vectors.size)
        vectors.hashes.forEach(::writeLong)
        write(vectors.data)
        flush()
    }

    fun stamp(input: InputStream, dimensions: Int): IndexStamp? = DataInputStream(input).run {
        if (readInt() != MAGIC || readInt() != dimensions) null else IndexStamp(readLong(), readLong(), readBoolean())
    }

    fun vectors(input: InputStream, dimensions: Int): CallVectors? = DataInputStream(input).run {
        stamp(this, dimensions) ?: return null
        val count = readInt()
        if (count !in 0..MOST) return null
        val hashes = LongArray(count) { readLong() }
        val data = ByteArray(count * dimensions)
        readFully(data)
        CallVectors(hashes, data, dimensions)
    }
}

class Near(val callId: String, val piece: Long, val score: Float)

object NearRank {
    private const val LETTERS = 3
    private const val IDEOGRAPHS = 2
    private const val SHORT = 80
    private const val SHORT_COST = 0.1f

    fun asks(query: String): Boolean {
        val points = query.codePoints().toArray()
        return points.count(Character::isLetter) >= LETTERS || points.count(Character::isIdeographic) >= IDEOGRAPHS
    }

    fun best(callId: String, vectors: CallVectors, query: FloatArray): Near? {
        if (vectors.size == 0) return null
        var at = 0
        var top = Float.NEGATIVE_INFINITY
        for (i in 0 until vectors.size) {
            val score = vectors.score(i, query)
            if (score > top) {
                top = score
                at = i
            }
        }
        return Near(callId, vectors.hashes[at], top)
    }

    fun order(found: List<Near>): List<Near> = found.sortedByDescending { it.score }

    fun fitting(score: Float, length: Int): Float = score - SHORT_COST * (1f - length.toFloat() / SHORT).coerceAtLeast(0f)

    fun top(found: List<Near>, count: Int, lengthOf: (Near) -> Int?): List<Near> {
        val best = mutableListOf<Pair<Near, Float>>()
        for (near in order(found)) {
            if (best.size == count && near.score <= best.last().second) break
            val score = fitting(near.score, lengthOf(near) ?: continue)
            val at = best.indexOfFirst { it.second < score }.let { if (it < 0) best.size else it }
            best.add(at, near to score)
            if (best.size > count) best.removeAt(count)
        }
        return best.map { it.first }
    }
}
