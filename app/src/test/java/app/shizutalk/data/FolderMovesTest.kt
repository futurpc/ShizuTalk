package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class FolderMovesTest {
    @Test
    fun exclusiveRunsOneBlockAtATime() {
        val inside = AtomicBoolean(false)
        val overlapped = AtomicBoolean(false)
        val order = Collections.synchronizedList(mutableListOf<String>())
        val firstIn = CountDownLatch(1)
        val done = CountDownLatch(2)
        val first = Thread {
            FolderMoves.exclusive {
                inside.set(true)
                firstIn.countDown()
                order.add("move start")
                Thread.sleep(150)
                order.add("move end")
                inside.set(false)
            }
            done.countDown()
        }
        val second = Thread {
            firstIn.await()
            FolderMoves.exclusive {
                if (inside.get()) overlapped.set(true)
                order.add("trim")
            }
            done.countDown()
        }
        first.start()
        second.start()
        done.await(5, TimeUnit.SECONDS)
        assertFalse(overlapped.get())
        assertEquals(listOf("move start", "move end", "trim"), order.toList())
    }

    @Test
    fun exclusiveReturnsTheBlockResult() {
        assertEquals(42, FolderMoves.exclusive { 42 })
    }

    @Test
    fun exclusiveIsReentrant() {
        assertEquals("inner", FolderMoves.exclusive { FolderMoves.exclusive { "inner" } })
    }
}
