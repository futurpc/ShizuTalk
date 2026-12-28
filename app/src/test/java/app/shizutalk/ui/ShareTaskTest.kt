package app.shizutalk.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger

class ShareTaskTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val task = ShareTask<File>(scope, revealAfterMs = 50)

    @After
    fun end() = scope.cancel()

    private fun until(check: (ShareTask.State<File>?) -> Boolean): ShareTask.State<File>? = runBlocking { withTimeout(5_000) { task.state.first { check(it) } } }

    @Test
    fun finishedShareWaitsUntilTaken() {
        val file = File("a.ogg")
        task.start("c1") { file }
        assertEquals(file, until { it?.done == true }?.result)
        assertNull(task.take("c2"))
        assertEquals(file, task.take("c1")?.result)
        assertNull(task.take("c1"))
        assertNull(task.state.value)
    }

    @Test
    fun slowShareShowsProgressAndRunsOnce() {
        val go = CountDownLatch(1)
        val runs = AtomicInteger()
        task.start("c1") { progress ->
            runs.incrementAndGet()
            progress(0.5f)
            go.await(5, SECONDS)
            File("a.ogg")
        }
        until { it?.slow == true && it.progress == 0.5f }
        task.start("c1") { runs.incrementAndGet(); null }
        go.countDown()
        assertEquals(File("a.ogg"), until { it?.done == true }?.result)
        assertEquals(1, runs.get())
    }

    @Test
    fun cancelStopsTheWorkAndDropsItsResult() {
        val started = CountDownLatch(1)
        val go = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        task.start("c1") { progress ->
            started.countDown()
            go.await(5, SECONDS)
            try {
                progress(0.1f)
            } catch (e: CancellationException) {
                stopped.countDown()
                throw e
            }
            File("old.ogg")
        }
        assertTrue(started.await(5, SECONDS))
        task.cancel("c1")
        assertNull(task.state.value)

        val next = CountDownLatch(1)
        task.start("c1") { next.await(5, SECONDS); File("new.ogg") }
        go.countDown()
        assertTrue(stopped.await(5, SECONDS))
        assertFalse(task.state.value?.done == true)
        next.countDown()
        assertEquals(File("new.ogg"), until { it?.done == true }?.result)
    }
}
