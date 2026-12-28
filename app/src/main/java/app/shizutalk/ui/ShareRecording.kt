@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.shizutalk.R
import app.shizutalk.calls.CallEdits
import app.shizutalk.data.CallRecord
import app.shizutalk.data.ShareCache
import app.shizutalk.data.Settings
import app.shizutalk.shell.AudioQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

private const val SHOW_PROGRESS_AFTER_MS = 300L

fun shareAudio(context: Context, file: File, text: String? = null) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val mime = AudioQuality.mime(file.extension)
    val send = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData(file.name, arrayOf(mime), ClipData.Item(uri))
    if (text != null) send.putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}

fun shareAudios(context: Context, files: List<File>) {
    if (files.size == 1) return shareAudio(context, files[0])
    val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }
    val mimes = files.map { AudioQuality.mime(it.extension) }
    val send = Intent(Intent.ACTION_SEND_MULTIPLE)
        .setType(mimes.distinct().singleOrNull() ?: "audio/*")
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData(files[0].name, mimes.distinct().toTypedArray(), ClipData.Item(uris[0])).apply {
        uris.drop(1).forEach { addItem(ClipData.Item(it)) }
    }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
        .onFailure { Toast.makeText(context, R.string.share_too_many, Toast.LENGTH_LONG).show() }
}

class ShareTask<T : Any>(private val scope: CoroutineScope, private val revealAfterMs: Long = SHOW_PROGRESS_AFTER_MS) {
    data class State<T>(val id: String, val run: Long, val slow: Boolean = false, val progress: Float = -1f, val done: Boolean = false, val result: T? = null)

    private val _state = MutableStateFlow<State<T>?>(null)
    val state: StateFlow<State<T>?> = _state
    private var job: Job? = null
    private var runs = 0L

    @Synchronized
    fun start(id: String, work: (onProgress: (Float) -> Unit) -> T?) {
        val now = _state.value
        if (now != null && now.id == id && !now.done) return
        job?.cancel()
        val run = ++runs
        _state.value = State(id, run)
        job = scope.launch {
            val self = coroutineContext[Job]
            val reveal = launch {
                delay(revealAfterMs)
                update(run) { it.copy(slow = true) }
            }
            val result = runCatching {
                work { p ->
                    if (self?.isActive == false) throw CancellationException()
                    update(run) { it.copy(progress = p) }
                }
            }.getOrNull()
            reveal.cancel()
            update(run) { it.copy(done = true, result = result) }
        }
    }

    @Synchronized
    fun cancel(id: String) {
        if (_state.value?.id != id) return
        job?.cancel()
        job = null
        _state.value = null
    }

    fun take(id: String): State<T>? {
        val now = _state.value ?: return null
        return now.takeIf { it.id == id && it.done && _state.compareAndSet(it, null) }
    }

    private fun update(run: Long, change: (State<T>) -> State<T>) = _state.update { if (it?.run == run) change(it) else it }
}

private val shares = ShareTask<File>(CoroutineScope(SupervisorJob() + Dispatchers.IO))
private val batches = ShareTask<List<File>>(CoroutineScope(SupervisorJob() + Dispatchers.IO))

private fun batchKey(ids: List<String>): String = ids.joinToString(",")

fun shareRecording(context: Context, call: CallRecord) {
    val app = context.applicationContext
    shares.start(call.id) { onProgress -> CallEdits.forSharing(app, call, Settings.get(app).recordQuality, onProgress) }
}

@Composable
fun ShareRecording(call: CallRecord) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val state by shares.state.collectAsState()
    DisposableEffect(call.id) {
        onDispose { if (activity?.isChangingConfigurations != true) shares.cancel(call.id) }
    }
    val share = state?.takeIf { it.id == call.id } ?: return
    if (share.done) {
        LaunchedEffect(share) {
            val done = shares.take(call.id) ?: return@LaunchedEffect
            val file = done.result
            if (file == null) Toast.makeText(context, R.string.storage_audio_unreadable, Toast.LENGTH_LONG).show()
            else shareAudio(context, file)
        }
        return
    }
    if (share.slow) SharingDialog(call.channels == 2, share.progress) { shares.cancel(call.id) }
}

fun shareCalls(context: Context, calls: List<CallRecord>) {
    val app = context.applicationContext
    val quality = Settings.get(app).recordQuality
    val ids = calls.map { it.id }
    batches.start(batchKey(ids)) { onProgress ->
        ShareCache.holding(ids) {
            calls.mapIndexedNotNull { i, call ->
                onProgress(i.toFloat() / calls.size)
                CallEdits.forSharing(app, call, quality) { p -> onProgress((i + p) / calls.size) }
            }
        }
    }
}

@Composable
fun ShareCalls(ids: List<String>, mixing: Boolean, onEnd: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val key = batchKey(ids)
    val state by batches.state.collectAsState()
    DisposableEffect(key) {
        onDispose { if (activity?.isChangingConfigurations != true) batches.cancel(key) }
    }
    val share = state?.takeIf { it.id == key }
    if (share == null) {
        LaunchedEffect(key) { onEnd() }
        return
    }
    if (share.done) {
        LaunchedEffect(share) {
            val done = batches.take(key) ?: return@LaunchedEffect
            val files = done.result.orEmpty()
            if (files.isEmpty()) Toast.makeText(context, R.string.storage_audio_unreadable, Toast.LENGTH_LONG).show()
            else shareAudios(context, files)
        }
        return
    }
    if (share.slow) SharingDialog(mixing, share.progress) { batches.cancel(key) }
}

@Composable
private fun SharingDialog(mixing: Boolean, progress: Float, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(36.dp))
                Spacer(Modifier.width(12.dp))
                val label = stringResource(if (mixing) R.string.share_mixing else R.string.row_working)
                Text(if (progress >= 0f) stringResource(R.string.progress_percent, label, formatPercent(progress)) else label)
            }
        },
        confirmButton = {},
        dismissButton = { DialogCancel(onClick = onCancel) },
    )
}
