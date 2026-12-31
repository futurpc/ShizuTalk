@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.material3.ButtonDefaults
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.calls.CallEdits
import app.shizutalk.data.CallRecord
import app.shizutalk.data.Segment
import app.shizutalk.data.Transcript
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RangeMode { CLIP, TRIM }

internal fun shownSecondChanged(old: ClosedFloatingPointRange<Float>, new: ClosedFloatingPointRange<Float>): Boolean =
    old.start.toLong() / 1000 != new.start.toLong() / 1000 || old.endInclusive.toLong() / 1000 != new.endInclusive.toLong() / 1000

private fun linesText(context: Context, call: CallRecord, lines: List<Segment>, startMs: Long, endMs: Long): String = buildString {
    appendLine(context.getString(R.string.clip_text_header, call.title, formatDuration(startMs), formatDuration(endMs)))
    lines.forEach { s ->
        val who = speakerName(context, s.speaker, call)
        appendLine(if (who != null) "$who: ${s.text}" else s.text)
    }
}.trim()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RangeSheet(call: CallRecord, transcript: Transcript?, mode: RangeMode, player: PlayerState, onDismiss: () -> Unit, onTrimmed: () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val total = (if (player.duration > 0) player.duration else call.durationMs).coerceAtLeast(1L)
    val segments = transcript?.segments.orEmpty()
    var range by remember { mutableStateOf(0f..total.toFloat()) }
    var first by remember { mutableStateOf<Int?>(null) }
    var last by remember { mutableStateOf<Int?>(null) }
    var withText by remember { mutableStateOf(false) }
    var asM4a by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<Int?>(null) }
    var closed by remember { mutableStateOf(false) }
    fun close() {
        if (closed) return
        closed = true
        onDismiss()
    }
    var progress by remember { mutableFloatStateOf(-1f) }
    var failed by remember { mutableStateOf(false) }
    var confirmKeep by remember { mutableStateOf<Boolean?>(null) }
    var previewing by remember { mutableStateOf(false) }
    val start = range.start.toLong()
    val end = range.endInclusive.toLong()
    val inRange = segments.filter { it.endMs > start && it.startMs < end }
    val m4aSource = isM4a(call)

    LaunchedEffect(previewing) {
        if (!previewing) return@LaunchedEffect
        player.seekTo(start)
        delay(400)
        while (player.playing && player.position < end) delay(40)
        if (player.playing) player.pause()
        previewing = false
    }

    fun pick(i: Int) {
        val f = first
        val l = last
        if (f == null || l == null || i in f..l) {
            first = i
            last = i
        } else if (i < f) {
            first = i
        } else {
            last = i
        }
        range = segments[first!!].startMs.coerceIn(0L, total).toFloat()..segments[last!!].endMs.coerceIn(0L, total).toFloat()
    }

    fun run(label: Int, work: suspend () -> Boolean) {
        busy = label
        failed = false
        progress = -1f
        scope.launch {
            val ok = runCatching { work() }.getOrDefault(false)
            if (ok) {
                scope.launch { sheetState.hide() }.invokeOnCompletion { close() }
            } else {
                busy = null
                failed = true
            }
        }
    }

    confirmKeep?.let { keep ->
        AlertDialog(
            onDismissRequest = { confirmKeep = null },
            title = { Text(stringResource(if (keep) R.string.trim_keep_title else R.string.trim_remove_title)) },
            text = {
                val body = stringResource(if (keep) R.string.trim_keep_text else R.string.trim_remove_text, formatDuration(start), formatDuration(end))
                Text(if (call.copyUri != null) body + " " + stringResource(R.string.trim_copy_note) else body)
            },
            confirmButton = {
                DialogConfirm(stringResource(if (keep) R.string.trim_keep_confirm else R.string.trim_remove_confirm), danger = true, onClick = {
                    confirmKeep = null
                    previewing = false
                    player.release()
                    run(R.string.trim_working) {
                        val ok = withContext(Dispatchers.IO) { CallEdits.trim(context, call.id, start, end, keep) }
                        if (ok) onTrimmed()
                        ok
                    }
                })
            },
            dismissButton = { DialogCancel(onClick = { confirmKeep = null }) },
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (busy == null) close() },
        sheetState = sheetState,
    ) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(if (mode == RangeMode.CLIP) R.string.clip_title else R.string.trim_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.range_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            RangeSlider(
                value = range,
                onValueChange = {
                    if (shownSecondChanged(range, it)) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    range = it
                    first = null
                    last = null
                },
                valueRange = 0f..total.toFloat(),
                enabled = busy == null,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatDuration(start), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.range_length, formatDuration(end - start)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                Text(formatDuration(end), style = MaterialTheme.typography.labelLarge)
            }
            if (player.ready) {
                TextButton(onClick = { if (previewing) { previewing = false; player.pause() } else previewing = true }, enabled = busy == null) {
                    Icon(if (previewing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (previewing) R.string.range_stop else R.string.range_preview))
                }
            }
            if (segments.isNotEmpty()) {
                Text(stringResource(R.string.range_lines), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(segments) { i, s ->
                        val selected = s.endMs > start && s.startMs < end
                        val who = speakerName(context, s.speaker, call)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    MaterialTheme.shapes.medium,
                                )
                                .selectable(selected = selected, enabled = busy == null, role = Role.Checkbox, onClick = { pick(i) })
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                if (who != null) "$who · ${formatDuration(s.startMs)}" else formatDuration(s.startMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(s.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (mode == RangeMode.CLIP) {
                if (segments.isNotEmpty()) CheckRow(stringResource(R.string.clip_with_text), withText && inRange.isNotEmpty(), enabled = busy == null && inRange.isNotEmpty()) { withText = it }
                if (!m4aSource) CheckRow(stringResource(R.string.clip_as_m4a), asM4a, enabled = busy == null) { asM4a = it }
            }
            busy?.let { label ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    LoadingIndicator(Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(if (progress >= 0f) stringResource(R.string.progress_percent, stringResource(label), formatPercent(progress)) else stringResource(label), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (failed) Text(stringResource(R.string.edit_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            val whole = start <= 0 && end >= total
            if (mode == RangeMode.CLIP) {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        previewing = false
                        val text = if (withText && inRange.isNotEmpty()) linesText(context, call, inRange, start, end) else null
                        val m4a = asM4a && !m4aSource
                        run(R.string.clip_working) {
                            val file = withContext(Dispatchers.IO) { CallEdits.clip(context, call, start, end, m4a) { p -> progress = p } }
                            if (file != null) shareAudio(context, file, text)
                            file != null
                        }
                    },
                    enabled = busy == null && end - start >= 500,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text(stringResource(R.string.clip_share)) }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { confirmKeep = false }, enabled = busy == null && !whole && total - (end - start) >= 500, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.trim_remove), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(shapes = ButtonDefaults.shapes(), onClick = { confirmKeep = true }, enabled = busy == null && !whole && end - start >= 500, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.trim_keep), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private fun isM4a(call: CallRecord): Boolean = call.audioFile.endsWith(".m4a")

@Composable
internal fun CheckRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun M4aDialog(call: CallRecord, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stereo = call.channels == 2
    var together by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.share_m4a)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.m4a_text))
                if (stereo) {
                    listOf(true to R.string.m4a_together, false to R.string.m4a_separate).forEach { (value, label) ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = together == value, enabled = !busy, role = Role.RadioButton, onClick = { together = value }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = together == value, onClick = null, enabled = !busy)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(label))
                        }
                    }
                }
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LoadingIndicator(Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.progress_percent, stringResource(R.string.m4a_working), formatPercent(progress)))
                    }
                }
                if (failed) Text(stringResource(R.string.edit_failed), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            DialogConfirm(stringResource(R.string.m4a_share), enabled = !busy, onClick = {
                busy = true
                failed = false
                scope.launch {
                    val file = withContext(Dispatchers.IO) { runCatching { CallEdits.m4a(context, call, mix = stereo && together) { p -> progress = p } }.getOrNull() }
                    busy = false
                    if (file != null) {
                        shareAudio(context, file)
                        onDismiss()
                    } else {
                        failed = true
                    }
                }
            })
        },
        dismissButton = { DialogCancel(onClick = onDismiss, enabled = !busy) },
    )
}
