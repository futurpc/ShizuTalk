package app.shizutalk.summary

import app.shizutalk.R
import app.shizutalk.work.ShownError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object LocalLlm {
    const val CONTEXT = 4096
    private const val THREADS = 4

    init {
        System.loadLibrary("shizutalk_llm")
    }

    var cpuOverride: String? = null
    val cpu: String by lazy { nativeInit(cpuOverride) }

    private external fun nativeInit(forced: String?): String
    private external fun nativeLoad(path: String, nCtx: Int, nThreads: Int): Long
    private external fun nativeCount(handle: Long, text: String): Int
    private external fun nativeGenerate(handle: Long, prompt: String, maxTokens: Int): ByteArray?
    private external fun nativeCancel(handle: Long)
    private external fun nativeFree(handle: Long)

    private val lock = Mutex()
    private var handle = 0L

    suspend fun <T> session(file: File, chat: ChatFormat, block: suspend Session.() -> T): T = lock.withLock {
        withContext(Dispatchers.Default) {
            handle = if (cpu.isEmpty()) 0L else nativeLoad(file.path, CONTEXT, THREADS)
            if (handle == 0L) throw ShownError(R.string.error_model_load)
            try {
                Session(handle, chat).block()
            } finally {
                nativeFree(handle)
                handle = 0L
            }
        }
    }

    fun cancel() {
        val h = handle
        if (h != 0L) nativeCancel(h)
    }

    class Session internal constructor(private val handle: Long, private val chat: ChatFormat) {
        fun tokens(system: String, user: String): Int = nativeCount(handle, chat.prompt(system, user))

        fun generate(system: String, user: String, maxTokens: Int): String {
            val bytes = nativeGenerate(handle, chat.prompt(system, user), maxTokens) ?: throw ShownError(R.string.error_model_stopped)
            return String(bytes, Charsets.UTF_8)
        }
    }
}
