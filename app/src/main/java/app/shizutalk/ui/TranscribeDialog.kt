@file:OptIn(ExperimentalMaterial3Api::class)

package app.shizutalk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallStore
import app.shizutalk.data.Settings
import app.shizutalk.transcription.Speech
import app.shizutalk.transcription.SpeechPack
import app.shizutalk.work.CallService
import app.shizutalk.work.Jobs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TranscribeDialog(ids: List<String>, onStarted: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val main = Speech.pack(context)
    val plan by produceState<TranscribePlan?>(null, ids, main) {
        value = withContext(Dispatchers.IO) { transcribePlan(ids.mapNotNull(CallStore::get), main, CallStore::transcript) }
    }
    val shown = plan ?: return
    if (shown.calls.isEmpty()) return LaunchedEffect(Unit) { onDismiss() }
    var pickedId by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val picked = pickedId?.let(SpeechPack::byId) ?: shown.packs.singleOrNull()
    if (searching) {
        LanguagePickerDialog(picked ?: main, onPick = { pickedId = it.id; searching = false }, onDismiss = { searching = false })
        return
    }
    val jobs by Jobs.running.collectAsState()
    val offered = remember(shown, jobs.keys) {
        val used = Settings.get(context).usedPacks.mapNotNull { SpeechPack.bySavedId(it, null) }
        offeredPacks(shown.packs, SpeechPack.listed(main, packsForPhone(context), used, Speech.modelsRoot(context))) { Speech.isInstalled(context, it) }
    }
    val missing = remember(picked, shown, jobs.keys) {
        (picked?.let(::listOf) ?: shown.packs).filterNot { Speech.isInstalled(context, it) }.distinctBy { it.jobKey() }
    }
    val job = missing.firstNotNullOfOrNull { jobs[it.jobKey()] }
    fun start(calls: List<PlannedCall>) {
        CallService.transcribe(context, calls.filter { call -> CallStore.get(call.id)?.let { !transcribing(it) } == true }.map { it.id to (picked ?: it.pack) })
        onStarted()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (shown.again) R.string.transcribe_again_title else R.string.transcribe)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                editedNote(shown)?.let { Text(it) }
                LanguageField(
                    picked,
                    offered,
                    each = shown.packs.size > 1,
                    note = when {
                        job != null -> withPercent(context, job.label, job.fraction)
                        missing.isNotEmpty() -> (missing.filter { picked == null }.map { packTitle(context, it) } + stringResource(R.string.pack_size, formatBytes(missing.sumOf { it.bytes() }))).joinToString(" · ")
                        picked == null -> shown.packs.joinToString(" · ") { packTitle(context, it) }
                        picked != main -> stringResource(R.string.transcribe_language_once, packTitle(main))
                        else -> null
                    },
                    onPick = { pickedId = it?.id },
                    onOther = { searching = true },
                )
                if (job != null) AppProgress(job.fraction, Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            val edited = shown.edited
            when {
                missing.isNotEmpty() -> DialogConfirm(stringResource(R.string.pack_download), enabled = job == null, onClick = {
                    Settings.get(context).usePacks(missing.map { it.id })
                    missing.forEach { CallService.download(context, it) }
                })
                edited.isEmpty() || shown.plain.isEmpty() ->
                    DialogConfirm(stringResource(if (shown.again) R.string.transcribe_again else R.string.transcribe), onClick = { start(shown.calls) })
                else -> DialogChoices(
                    risky = stringResource(R.string.transcribe_again_include_edited), onRisky = { start(shown.calls) },
                    safe = stringResource(R.string.transcribe_again_skip_edited), onSafe = { start(shown.plain) },
                )
            }
        },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
private fun editedNote(plan: TranscribePlan): String? {
    val edited = plan.edited.size
    return when {
        edited == 0 -> null
        plan.calls.size == 1 -> stringResource(R.string.transcribe_again_text)
        plan.plain.isEmpty() -> pluralStringResource(R.plurals.transcribe_again_edited_all, edited, edited)
        else -> pluralStringResource(R.plurals.transcribe_again_edited_some, edited, edited)
    }
}

@Composable
private fun LanguageField(picked: SpeechPack?, offered: List<SpeechPack>, each: Boolean, note: String?, onPick: (SpeechPack?) -> Unit, onOther: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = picked?.let { packTitle(it) } ?: stringResource(R.string.transcribe_language_each),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.language_packs)) },
            supportingText = note?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (each) DropdownMenuItem(text = { Text(stringResource(R.string.transcribe_language_each)) }, onClick = { open = false; onPick(null) })
            offered.forEach { pack ->
                DropdownMenuItem(text = { Text(packTitle(pack)) }, onClick = { open = false; onPick(pack) })
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(R.string.language_other)) }, onClick = { open = false; onOther() })
        }
    }
}
