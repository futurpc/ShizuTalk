package app.shizutalk.search

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.sqrt

class CallVectorsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dims = 64
    private val random = Random(7)

    private fun unit(): FloatArray {
        val v = FloatArray(dims) { random.nextGaussian().toFloat() }
        val norm = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
        return FloatArray(dims) { v[it] / norm }
    }

    private fun dot(a: FloatArray, b: FloatArray) = a.indices.sumOf { (a[it] * b[it]).toDouble() }.toFloat()

    private fun pack(vararg v: Pair<Long, FloatArray>) = CallVectors.of(v.map { it.first to CallVectors.compress(it.second) }, dims)

    private fun store(version: String = "v1", budget: Long = 1_000_000) = VectorStore(File(tmp.root, "index"), version, dims, budget)

    private val stamp = IndexStamp(10, 20, true)

    @Test fun oneByteANumberKeepsTheScore() {
        repeat(50) {
            val query = unit()
            val vector = unit()
            assertTrue(abs(dot(query, vector) - pack(1L to vector).score(0, query)) < 0.01f)
        }
    }

    @Test fun theBestPieceIsTheScoreOfTheCall() {
        val query = unit()
        val near = NearRank.best("a", pack(1L to unit(), 2L to query, 3L to unit()), query)!!
        assertEquals(2L, near.piece)
        assertTrue(near.score > 0.99f)
        assertNull(NearRank.best("a", pack(), query))
    }

    @Test fun theClosestCallComesFirst() {
        assertEquals(listOf("b", "c", "a"), NearRank.order(listOf(Near("a", 1, 0.1f), Near("b", 1, 0.9f), Near("c", 1, 0.4f))).map { it.callId })
    }

    @Test fun anEmptyVectorNeverWins() {
        assertEquals(-1f, pack(1L to FloatArray(dims)).score(0, unit()))
    }

    @Test fun shortAndNumericQueriesAreNotAsked() {
        listOf("", "  ", "ab", "5550100", "12 34", "a 1").forEach { assertFalse(it, NearRank.asks(it)) }
        listOf("tax", "חרקים בבית", "保険", "flight 12").forEach { assertTrue(it, NearRank.asks(it)) }
    }

    @Test fun aStampCoversOnlyTheSameFinishedText() {
        assertTrue(stamp.covers(10, 20))
        assertFalse(stamp.covers(11, 20))
        assertFalse(stamp.covers(10, 21))
        assertFalse(stamp.copy(complete = false).covers(10, 20))
    }

    @Test fun savedVectorsComeBack() {
        val vectors = pack(5L to unit(), -6L to unit())
        assertTrue(store().write("a", stamp, vectors) { true })
        val again = store()
        assertEquals(stamp, again.stamp("a"))
        val read = again.read("a")!!
        assertArrayEquals(vectors.hashes, read.hashes)
        assertArrayEquals(vectors.data, read.data)
        assertEquals(1, read.indexOf(-6L))
        assertTrue(again.bytes() < 2L * (dims + 8) + 40)
    }

    @Test fun aCallWithNothingSaidIsStillDone() {
        store().write("a", stamp, pack()) { true }
        assertEquals(stamp, store().stamp("a"))
        assertEquals(0, store().read("a")!!.size)
    }

    @Test fun aDeletedCallLeavesNothing() {
        val store = store()
        store.write("a", stamp, pack(1L to unit())) { true }
        store.read("a")
        store.remove("a")
        assertNull(store.stamp("a"))
        assertNull(store.read("a"))
        assertEquals(0L, store.bytes())
        assertFalse(store.write("a", stamp, pack(1L to unit())) { false })
        assertEquals(0L, store.bytes())
    }

    @Test fun clearingRemovesEverything() {
        val store = store()
        store.write("a", stamp, pack(1L to unit())) { true }
        store.clear()
        assertTrue(store.ids().isEmpty())
        assertFalse(File(tmp.root, "index/v1").exists())
        assertTrue(store.write("b", stamp, pack(1L to unit())) { true })
        assertEquals(setOf("b"), store.ids())
    }

    @Test fun anotherModelVersionStartsOver() {
        store("v1").write("a", stamp, pack(1L to unit())) { true }
        val next = store("v2")
        assertTrue(next.ids().isEmpty())
        assertFalse(File(tmp.root, "index/v1").exists())
    }

    @Test fun damagedAndUnfinishedFilesAreThrownAway() {
        store().write("good", stamp, pack(1L to unit())) { true }
        val dir = File(tmp.root, "index/v1")
        File(dir, "bad.vec").writeBytes(byteArrayOf(1, 2, 3))
        File(dir, "half.tmp").writeBytes(byteArrayOf(1))
        File(dir, "good.vec").copyTo(File(dir, "cut.vec")).let { it.writeBytes(it.readBytes().copyOf(60)) }
        val store = store()
        assertEquals(setOf("good", "cut"), store.ids())
        assertNull(store.read("cut"))
        assertEquals(setOf("good"), store.ids())
        assertEquals(listOf("good.vec"), dir.list()!!.toList())
    }

    @Test fun callsOverTheMemoryBudgetAreReadFromDisk() {
        val store = store(budget = dims * 2L)
        repeat(5) { store.write("c$it", stamp, pack(it.toLong() to unit())) { true } }
        repeat(2) { repeat(5) { i -> assertNotNull(store.read("c$i")) } }
    }
}
