package app.shizutalk.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

object FolderMoves {
    data class Progress(val toFolder: Boolean, val done: Int, val total: Int, val failed: Int, val finished: Boolean)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = ReentrantLock()
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress

    fun settle(context: Context, id: String) {
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                val settings = Settings.get(app)
                val tree = settings.storageFolder ?: return@withLock
                val record = CallStore.get(id) ?: return@withLock
                if (Placement.settleNow(record, settings.storageFolderSince)) Recordings.toFolder(app, record, Uri.parse(tree))
            }
        }
    }

    fun sweep(context: Context) {
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                CallStore.init(app)
                val all = CallStore.calls.value + CallStore.bin.value
                all.filter { it.audioUri != null }.forEach { call ->
                    Placement.check(call, Recordings.docSize(app, Uri.parse(call.audioUri)) > 0)?.let { fixed ->
                        CallStore.update(call.id) { if (it.audioUri == call.audioUri) fixed else it }
                    }
                }
                val settings = Settings.get(app)
                val tree = settings.storageFolder ?: return@withLock
                val now = System.currentTimeMillis()
                CallStore.calls.value.filter { Placement.settleLater(it, settings.storageFolderSince, now) }.forEach { call ->
                    Recordings.toFolder(app, call, Uri.parse(tree))
                }
            }
        }
    }

    fun <T> exclusive(block: () -> T): T = lock.withLock(block)

    fun count(toFolder: Boolean): Int = CallStore.calls.value.count { if (toFolder) Placement.movable(it) else Placement.returnable(it) }

    fun moveAll(context: Context, toFolder: Boolean) {
        val app = context.applicationContext
        if (_progress.value?.finished == false) return
        scope.launch {
            lock.withLock {
                val tree = if (toFolder) Settings.get(app).storageFolder?.let(Uri::parse) ?: return@withLock else null
                val targets = CallStore.calls.value.filter { if (toFolder) Placement.movable(it) else Placement.returnable(it) }
                var failed = 0
                _progress.value = Progress(toFolder, 0, targets.size, 0, finished = false)
                targets.forEachIndexed { i, call ->
                    val current = CallStore.get(call.id)
                    val ok = current != null && (if (tree != null) Recordings.toFolder(app, current, tree) else Recordings.toApp(app, current)) != null
                    if (!ok) failed++
                    _progress.value = Progress(toFolder, i + 1, targets.size, failed, finished = false)
                }
                _progress.value = Progress(toFolder, targets.size, targets.size, failed, finished = true)
            }
        }
    }

    fun dismiss() {
        if (_progress.value?.finished == true) _progress.value = null
    }
}
