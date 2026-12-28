package app.shizutalk.search

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PiecesTest {
    private fun lines(vararg text: String) = text.mapIndexed { i, t -> Segment(i * 1000L, i * 1000L + 900, Speaker.ME, t) }
    private val mixed = lines("alpha beta gamma", "delta", "  ", "epsilon zeta eta theta iota kappa lambda mu nu xi", "x".repeat(45), "one two", "three four five", "six")

    @Test fun wholeLinesArePackedWithOneLineOfOverlap() {
        assertEquals(
            listOf(
                "alpha beta gamma\ndelta", "epsilon zeta eta theta iota", "kappa lambda mu nu xi", "x".repeat(30),
                "x".repeat(15) + "\none two", "one two\nthree four five\nsix",
            ),
            Pieces.of(mixed, null, 30).map { it.text },
        )
    }

    @Test fun overlapIsDroppedWhenItDoesNotFit() {
        assertEquals(
            listOf("alpha beta gamma", "delta", "epsilon zeta eta", "theta iota kappa", "lambda mu nu xi", "x".repeat(20), "x".repeat(20), "xxxxx\none two", "three four five\nsix"),
            Pieces.of(mixed, null, 20).map { it.text },
        )
    }

    @Test fun aPieceKnowsWhereItsFirstLineStarts() {
        assertEquals(listOf(0L, 3000L, 3000L, 4000L, 4000L, 5000L), Pieces.of(mixed, null, 30).map { it.startMs })
    }

    @Test fun theTitleLeadsThePieceWhenThereIsOne() {
        assertEquals("Greta: hello", Pieces.of(lines("hello"), "Greta").single().input)
        assertEquals("hello", Pieces.of(lines("hello"), null).single().input)
    }

    @Test fun aNumberAloneIsNotATitle() {
        val call = CallRecord(id = "a", startedAt = 0, audioFile = "a.ogg", number = "5550100")
        assertNull(Pieces.titleOf(call))
        assertEquals("Greta", Pieces.titleOf(call.copy(name = "Greta")))
        assertEquals("Invoice", Pieces.titleOf(call.copy(name = "Greta", customName = " Invoice ")))
    }

    @Test fun nothingSaidMeansNoPieces() {
        assertTrue(Pieces.of(emptyList(), "Greta").isEmpty())
        assertTrue(Pieces.of(lines(" ", ""), "Greta").isEmpty())
    }

    @Test fun editingOneLineChangesOnlyThePiecesThatHoldIt() {
        val text = List(40) { "line number $it with a few more words in it" }
        val before = Pieces.of(lines(*text.toTypedArray()), "Greta").map { it.hash }
        val after = Pieces.of(lines(*text.toMutableList().also { it[35] = "line number 35 with a few more werds in it" }.toTypedArray()), "Greta").map { it.hash }
        assertEquals(before.size, after.size)
        assertEquals(1, before.zip(after).count { (a, b) -> a != b })
    }

    @Test fun aRenameChangesEveryPiece() {
        val a = Pieces.of(mixed, "Greta", 30).map { it.hash }
        val b = Pieces.of(mixed, "Nora", 30).map { it.hash }
        a.zip(b).forEach { (x, y) -> assertNotEquals(x, y) }
    }

    @Test fun aCutNeverSplitsAnEmoji() {
        val pieces = Pieces.of(lines("a" + "\uD83D\uDE00".repeat(20)), null, 10).map { it.text }
        assertEquals("a" + "\uD83D\uDE00".repeat(20), pieces.joinToString(""))
        pieces.forEach { assertTrue(!it.last().isHighSurrogate() && !it.first().isLowSurrogate()) }
    }
}
