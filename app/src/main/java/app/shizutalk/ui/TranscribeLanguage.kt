package app.shizutalk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.Transcript
import app.shizutalk.transcription.SpeechPack

@Composable
fun TranscribeLanguageDialog(
    current: SpeechPack,
    languages: List<SpeechPack>,
    edited: Boolean,
    enabled: Boolean,
    contact: String?,
    remembered: Boolean,
    onPick: (SpeechPack, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf(current.id) }
    var remember by rememberSaveable { mutableStateOf(remembered) }
    val pack = languages.firstOrNull { it.id == picked }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transcribe_language_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (edited) Text(stringResource(R.string.transcribe_again_text))
                LazyColumn(Modifier.selectableGroup().weight(1f, fill = false).heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(languages, key = { it.id }) { language ->
                        ChoiceRow(selected = language.id == picked, enabled = true, onClick = { picked = language.id }) {
                            Text(packTitle(language), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                if (contact != null) CheckRow(stringResource(R.string.transcribe_language_remember, isolate(contact)), remember, enabled = true) { remember = it }
            }
        },
        confirmButton = { DialogConfirm(stringResource(R.string.transcribe_again), onClick = { pack?.let { onPick(it, remember) } }, enabled = enabled && pack != null) },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
fun transcriptLanguage(transcript: Transcript): String? {
    val title = packTitle(SpeechPack.byId(transcript.packId) ?: return null)
    val sure = transcript.detected ?: return title
    return stringResource(R.string.language_detected, title, formatPercent(sure))
}
