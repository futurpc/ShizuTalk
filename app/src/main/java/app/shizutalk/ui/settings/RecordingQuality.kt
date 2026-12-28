@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui.settings

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.ui.formatMegabytes
import app.shizutalk.data.Settings
import app.shizutalk.shell.AudioQuality
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingQualityRow() {
    val settings = Settings.get(LocalContext.current)
    var format by remember { mutableStateOf(settings.recordFormat) }
    var quality by remember { mutableStateOf(settings.recordQuality) }
    var mono by remember { mutableStateOf(settings.recordMono) }
    var open by remember { mutableStateOf(false) }
    val summary = stringResource(
        R.string.quality_summary,
        stringResource(formatShort(format)),
        stringResource(qualityLabel(quality)),
        stringResource(if (mono) R.string.channels_mono else R.string.channels_stereo),
    )
    ClickRow(stringResource(R.string.quality_title), summary) { open = true }
    if (!open) return
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = { open = false }, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(stringResource(R.string.quality_title), style = MaterialTheme.typography.titleLarge)
            Options(
                stringResource(R.string.quality_format),
                AudioQuality.FORMATS,
                format,
                { stringResource(formatName(it)) },
                stringResource(formatHint(format)),
            ) { format = it; settings.recordFormat = it }
            Options(
                stringResource(R.string.quality_level),
                listOf(AudioQuality.SMALL, AudioQuality.STANDARD, AudioQuality.HIGH),
                quality,
                { stringResource(qualityLabel(it)) },
                stringResource(R.string.quality_size, formatMegabytes(AudioQuality.mbPerHour(format, if (mono) 1 else 2, quality).toDouble())),
            ) { quality = it; settings.recordQuality = it }
            Options(
                stringResource(R.string.quality_channels),
                listOf(false, true),
                mono,
                { stringResource(if (it) R.string.channels_mono else R.string.channels_stereo) },
                stringResource(if (mono) R.string.channels_mono_hint else R.string.channels_stereo_hint),
            ) { mono = it; settings.recordMono = it }
            Text(stringResource(R.string.quality_next_call), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                shapes = ButtonDefaults.shapes(),
                onClick = { scope.launch { sheet.hide() }.invokeOnCompletion { open = false } },
                modifier = Modifier.align(Alignment.End),
            ) { Text(stringResource(R.string.done)) }
        }
    }
}

@Composable
private fun <T> Options(title: String, options: List<T>, selected: T, label: @Composable (T) -> String, hint: String, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips(options, selected, label, onSelect = onPick)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun formatShort(format: String): Int = when (format) {
    AudioQuality.AAC -> R.string.format_aac_short
    AudioQuality.MP3 -> R.string.format_mp3_short
    else -> R.string.format_opus_short
}

fun formatName(format: String): Int = when (format) {
    AudioQuality.AAC -> R.string.format_aac
    AudioQuality.MP3 -> R.string.format_mp3
    else -> R.string.format_opus
}

private fun formatHint(format: String): Int = when (format) {
    AudioQuality.AAC -> R.string.format_aac_hint
    AudioQuality.MP3 -> R.string.format_mp3_hint
    else -> R.string.format_opus_hint
}

fun qualityLabel(q: Int): Int = when (q) {
    AudioQuality.SMALL -> R.string.quality_small
    AudioQuality.HIGH -> R.string.quality_high
    else -> R.string.quality_standard
}
