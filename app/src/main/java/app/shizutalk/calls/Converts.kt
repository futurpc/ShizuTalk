package app.shizutalk.calls

import android.content.Context
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

object Converts {
    data class Progress(
        val format: String,
        val done: Int,
        val total: Int,
        val failed: Int,
        val current: Float,
        val finished: Boolean,
    ) {
        val fraction: Float get() = if (total == 0) 1f else ((done + current) / total).coerceIn(0f, 1f)
    }

    enum class DriveNote { DOWNLOAD, CONNECT }

    data class Plan(val todo: List<String>, val same: Int, val inDrive: Int, val gone: Int) {
        val ready: Int get() = todo.size + same

        fun driveNote(driveConnected: Boolean): DriveNote? = when {
            inDrive == 0 -> null
            driveConnected -> DriveNote.DOWNLOAD
            else -> DriveNote.CONNECT
        }
    }

    fun onPhone(call: CallRecord): Boolean = !call.inProgress && !call.audioDeleted

    fun plan(calls: List<CallRecord>, format: String): Plan {
        val (ready, rest) = calls.partition(::onPhone)
        val (same, todo) = ready.partition { Formats.of(it) == format }
        val ended = rest.filterNot { it.inProgress }
        return Plan(todo.map { it.id }, same.size, ended.count { it.onlyInDrive }, ended.count { !it.onlyInDrive })
    }

    fun offered(calls: List<CallRecord>, canDownload: Boolean): Boolean =
        calls.any(::onPhone) || (canDownload && calls.any { it.onlyInDrive })

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress

    val running: Boolean get() = _progress.value?.finished == false

    fun start(context: Context, ids: List<String>, format: String): Boolean {
        if (running || ids.isEmpty()) return false
        val app = context.applicationContext
        val quality = Settings.get(app).recordQuality
        _progress.value = Progress(format, 0, ids.size, 0, 0f, finished = false)
        scope.launch {
            var failed = 0
            ids.forEachIndexed { i, id ->
                val call = CallStore.get(id)
                val ok = call != null && runCatching {
                    Formats.convert(app, id, format, quality) { p ->
                        _progress.value = Progress(format, i, ids.size, failed, p, finished = false)
                    }
                }.getOrDefault(false)
                if (!ok) failed++
                _progress.value = Progress(format, i + 1, ids.size, failed, 0f, finished = false)
            }
            _progress.value = Progress(format, ids.size, ids.size, failed, 0f, finished = true)
        }
        return true
    }

    fun dismiss() {
        if (_progress.value?.finished == true) _progress.value = null
    }
}
