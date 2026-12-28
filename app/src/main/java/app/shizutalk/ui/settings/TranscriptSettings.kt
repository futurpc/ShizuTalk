package app.shizutalk.ui.settings

import android.icu.text.ListFormatter
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.Icons
import app.shizutalk.ui.DangerButton
import app.shizutalk.ui.ActionButton
import app.shizutalk.ui.AppProgress
import app.shizutalk.ui.AppLanguage
import app.shizutalk.ui.DialogCancel
import app.shizutalk.ui.DialogConfirm
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.transcription.Speech
import app.shizutalk.transcription.SpeechPack
import app.shizutalk.ui.LanguagesInfoButton
import app.shizutalk.ui.LanguagesInfoDialog
import app.shizutalk.ui.Readiness
import app.shizutalk.ui.packTitle
import app.shizutalk.ui.formatBytes
import app.shizutalk.ui.formatPercent
import app.shizutalk.work.CallService
import app.shizutalk.work.Jobs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TranscriptsPage(jobs: Map<String, Jobs.Progress>, onChanged: () -> Unit) {
    val context = LocalContext.current
    val settings = observedSettings()
    var info by remember { mutableStateOf<SpeechPack?>(null) }
    var tick by remember { mutableStateOf(0) }
    info?.let { LanguagesInfoDialog(it) { info = null } }
    fun changed() { tick++; onChanged() }

    Group {
        SwitchRow(stringResource(R.string.auto_transcribe), stringResource(R.string.auto_transcribe_hint), settings.autoTranscribe) {
            settings.autoTranscribe = it
            onChanged()
        }
    }
    Section(stringResource(R.string.language_packs))
    @Suppress("UNUSED_EXPRESSION") tick
    val current = Speech.pack(context)
    Group {
        (listOf(current) + SpeechPack.ordered(LocalLocale.current.platformLocale).filter { it != current }).forEach { pack ->
            PackRow(pack, selected = pack == current, job = jobs[pack.jobKey()], onSelect = {
                settings.packId = pack.id
                changed()
            }, onInfo = { info = pack }, onChanged = { changed() })
        }
    }
    Note(stringResource(R.string.language_packs_note))
}

@Composable
private fun PackRow(pack: SpeechPack, selected: Boolean, job: Jobs.Progress?, onSelect: () -> Unit, onInfo: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val installed = Speech.isInstalled(context, pack)
    val update = installed && Speech.hasUpdate(context, pack)
    val fits = Speech.fits(context, pack)
    val title = packTitle(pack)
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val delete: () -> Unit = { scope.launch { withContext(Dispatchers.IO) { Speech.delete(context, pack) }; onChanged() } }
    Row(
        Modifier.tile().clickable(enabled = fits, onClick = onSelect).heightIn(min = 64.dp).padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect, enabled = fits)
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = false))
                if (pack.isMultilingual) LanguagesInfoButton(onInfo)
            }
            val sub = when {
                !fits -> stringResource(R.string.pack_too_big)
                update -> stringResource(R.string.pack_update_available, formatBytes(pack.bytes()))
                installed -> stringResource(R.string.pack_installed, formatBytes(pack.bytes()))
                else -> stringResource(R.string.pack_size, formatBytes(pack.bytes()))
            }
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (job != null) {
                val f = job.fraction
                AppProgress(f, Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp))
            }
        }
        if (job != null) {
            job.fraction?.let { Text(formatPercent(it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        } else if (fits) {
            if (update) ActionButton(stringResource(R.string.pack_update), onClick = { CallService.download(context, pack) }, icon = Icons.Rounded.Download)
            else if (installed) DangerButton(stringResource(R.string.pack_delete), onClick = { if (Speech.sharing(context, pack).size > 1) confirmDelete = true else delete() })
            else ActionButton(stringResource(R.string.pack_download_short), onClick = { CallService.download(context, pack); onSelect() }, icon = Icons.Rounded.Download)
        }
    }
    if (confirmDelete) {
        val languages = ListFormatter.getInstance(AppLanguage.ui(context)).format(Speech.sharing(context, pack).map { packTitle(context, it) })
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.pack_delete_shared_title)) },
            text = { Text(stringResource(R.string.pack_delete_shared_text, languages)) },
            confirmButton = { DialogConfirm(stringResource(R.string.pack_delete), onClick = { confirmDelete = false; delete() }, danger = true) },
            dismissButton = { DialogCancel(onClick = { confirmDelete = false }) },
        )
    }
}

@Composable
fun transcriptsSummary(readiness: Readiness): String {
    val settings = observedSettings()
    val context = LocalContext.current
    val pack = readiness.pack
    val language = if (pack.isMultilingual) stringResource(R.string.pack_multilingual_short) else packTitle(pack)
    val mode = stringResource(if (settings.autoTranscribe) R.string.settings_after_each_call else R.string.settings_when_you_ask)
    val state = when {
        !readiness.packInstalled -> stringResource(R.string.transcripts_summary_missing, language)
        Speech.hasUpdate(context, pack) -> stringResource(R.string.transcripts_summary_update, language)
        else -> language
    }
    return "$mode · $state"
}
