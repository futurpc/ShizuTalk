package app.shizutalk.search

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class NearRankTest {
    private fun ids(found: List<Near>) = found.map { it.callId }

    @Test
    fun aFewWordsRankBelowARealConversation() {
        val found = listOf(Near("bye", 1, 0.50f), Near("vet", 2, 0.47f), Near("far", 3, 0.30f))
        val lengths = mapOf("bye" to 10, "vet" to 300, "far" to 300)
        assertEquals(listOf("vet", "bye", "far"), ids(NearRank.top(found, 3) { lengths[it.callId] }))
    }

    @Test
    fun aShortCallThatFitsWellStaysFirst() {
        val found = listOf(Near("short", 1, 0.70f), Near("long", 2, 0.50f))
        assertEquals(listOf("short", "long"), ids(NearRank.top(found, 2) { if (it.callId == "short") 20 else 300 }))
    }

    @Test
    fun aMissingTextIsLeftOut() {
        val found = listOf(Near("gone", 1, 0.9f), Near("here", 2, 0.5f))
        assertEquals(listOf("here"), ids(NearRank.top(found, 2) { if (it.callId == "gone") null else 200 }))
    }

    @Test
    fun asksForNothingWhenNothingIsWanted() {
        assertEquals(emptyList<String>(), ids(NearRank.top(emptyList(), 5) { 100 }))
    }

    @Test
    fun stoppingEarlyGivesTheSameOrderAsLookingAtEverything() {
        val random = Random(7)
        repeat(200) {
            val found = List(60) { i -> Near("c$i", i.toLong(), random.nextFloat() * 0.3f + 0.3f) }
            val lengths = found.associate { it.callId to random.nextInt(1, 200) }
            val all = found.sortedByDescending { NearRank.fitting(it.score, lengths.getValue(it.callId)) }.take(10)
            assertEquals(ids(all), ids(NearRank.top(found, 10) { lengths[it.callId] }))
        }
    }
}
