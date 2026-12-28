package app.shizutalk.search

import android.os.Process
import app.shizutalk.summary.LocalLlm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

object Embedder {
    private const val CONTEXT = 768
    private const val QUERY_THREADS = 4
    private const val INDEX_THREADS = 2
    private const val IDLE_MS = 30_000L

    @Volatile var onClosed: (() -> Unit)? = null

    private external fun nativeOpen(path: String, nCtx: Int): Long
    private external fun nativeEmbed(handle: Long, text: String, nThreads: Int): FloatArray?
    private external fun nativeCancel(handle: Long)
    private external fun nativeClose(handle: Long)

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "embedder") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + worker)
    private val turn = Mutex()
    private val guard = Any()
    private val asking = AtomicInteger()
    private var handle = 0L
    @Volatile private var indexing = false
    @Volatile private var idle: Job? = null

    val open: Boolean get() = synchronized(guard) { handle != 0L }

    suspend fun query(model: File, text: String): FloatArray? {
        asking.incrementAndGet()
        try {
            if (indexing) interrupt()
            return turn.withLock { embed(model, text, QUERY_THREADS, Process.THREAD_PRIORITY_DEFAULT) }
        } finally {
            asking.decrementAndGet()
        }
    }

    suspend fun index(model: File, text: String, allowed: () -> Boolean): FloatArray? = turn.withLock {
        if (asking.get() > 0 || !allowed()) return null
        indexing = true
        try {
            embed(model, text, INDEX_THREADS, Process.THREAD_PRIORITY_BACKGROUND)
        } finally {
            indexing = false
        }
    }

    private suspend fun embed(model: File, text: String, threads: Int, priority: Int): FloatArray? = withContext(worker) {
        idle?.cancel()
        try {
            Process.setThreadPriority(priority)
            val h = open(model)
            nativeEmbed(h, text, threads)
        } finally {
            idle = scope.launch {
                delay(IDLE_MS)
                close()
            }
        }
    }

    private fun open(model: File): Long {
        synchronized(guard) { if (handle != 0L) return handle }
        val opened = if (LocalLlm.cpu.isEmpty()) 0L else nativeOpen(model.path, CONTEXT)
        if (opened == 0L) throw IOException("The search model did not load")
        synchronized(guard) { handle = opened }
        return opened
    }

    fun interrupt() = synchronized(guard) { if (handle != 0L) nativeCancel(handle) }

    suspend fun release() {
        interrupt()
        close()
    }

    private suspend fun close() {
        if (!open && !turn.isLocked) return
        turn.withLock {
            withContext(worker) {
                val h = synchronized(guard) { handle.also { handle = 0L } }
                if (h != 0L) {
                    nativeClose(h)
                    onClosed?.invoke()
                }
            }
        }
    }
}
