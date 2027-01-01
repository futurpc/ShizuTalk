package app.shizutalk.ui.settings

import android.icu.text.ListFormatter
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.ContactLanguage
import app.shizutalk.data.ContactLanguages
import app.shizutalk.transcription.Speech
import app.shizutalk.transcription.SpeechPack
import app.shizutalk.ui.LanguagePickerDialog
import app.shizutalk.ui.Readiness
import app.shizutalk.ui.isolate
import app.shizutalk.ui.packStatus
import app.shizutalk.ui.packTitle
import app.shizutalk.ui.packsByTitle
import app.shizutalk.ui.packsForPhone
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
    var picking by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0) }
    fun changed() { tick++; onChanged() }
    fun select(pack: SpeechPack) { settings.packId = pack.id; changed() }

    Group {
        SwitchRow(stringResource(R.string.auto_transcribe), stringResource(R.string.auto_transcribe_hint), settings.autoTranscribe) {
            settings.autoTranscribe = it
            onChanged()
        }
    }
    Section(stringResource(R.string.language_packs))
    @Suppress("UNUSED_EXPRESSION") tick
    val current = Speech.pack(context)
    if (picking) LanguagePickerDialog(current, onPick = { picking = false; select(it) }, onDismiss = { picking = false })
    val used = settings.usedPacks.mapNotNull { SpeechPack.bySavedId(it, null) }
    val shown = SpeechPack.listed(current, packsForPhone(context), used, Speech.modelsRoot(context))
    val count = SpeechPack.languages()
    Group {
        shown.forEach { pack ->
            key(pack.id) {
                PackRow(pack, selected = pack == current, job = jobs[pack.jobKey()], onSelect = { select(pack) }, onChanged = { changed() })
            }
        }
        ClickRow(stringResource(R.string.language_other), pluralStringResource(R.plurals.languages_title, count, count)) { picking = true }
    }
    Note(stringResource(R.string.language_packs_note))
    DetectLanguageSection(tick, jobs)
    ContactLanguagesSection()
}

@Composable
private fun DetectLanguageSection(tick: Int, jobs: Map<String, Jobs.Progress>) {
    val context = LocalContext.current
    val settings = observedSettings()
    val installed = remember(tick, jobs.keys, settings.packId) { Speech.installed(context) }
    val off = settings.detectOff
    Section(stringResource(R.string.detect_section))
    Group {
        SwitchRow(stringResource(R.string.detect_language), stringResource(R.string.detect_language_hint), settings.detectLanguage) { settings.detectLanguage = it }
        if (settings.detectLanguage) {
            installed.forEach { pack ->
                key(pack.id) {
                    SwitchRow(packTitle(pack), null, pack.id !in off) { on -> settings.detectOff = if (on) off - pack.id else off + pack.id }
                }
            }
        }
    }
    Note(stringResource(if (settings.detectLanguage && installed.count { it.id !in off } < 2) R.string.detect_need_two else R.string.detect_note))
}

@Composable
private fun ContactLanguagesSection() {
    val context = LocalContext.current
    val contacts = ContactLanguages.get(context)
    val version by contacts.version.collectAsState()
    val items = remember(version) { contacts.entries.sortedBy { (it.name ?: it.number).lowercase() } }
    if (items.isEmpty()) return
    Section(stringResource(R.string.contact_languages))
    Group {
        items.forEach { entry -> key(entry.number) { ContactLanguageRow(entry, onRemove = { contacts.remove(entry.number) }) } }
    }
    Note(stringResource(R.string.contact_languages_note))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContactLanguageRow(entry: ContactLanguage, onRemove: () -> Unit) {
    val language = SpeechPack.byId(entry.packId)?.let { packTitle(it) }
    Row(
        Modifier.tile().heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(isolate(entry.name ?: entry.number), style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(language, entry.number.takeIf { entry.name != null }?.let(::isolate)).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onRemove) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.rules_remove))
        }
    }
}

@Composable
private fun PackRow(pack: SpeechPack, selected: Boolean, job: Jobs.Progress?, onSelect: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val installed = Speech.isInstalled(context, pack)
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val delete: () -> Unit = { scope.launch { withContext(Dispatchers.IO) { Speech.delete(context, pack) }; onChanged() } }
    Row(
        Modifier.tile().clickable(onClick = onSelect).heightIn(min = 64.dp).padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(packTitle(pack), style = MaterialTheme.typography.bodyLarge)
            Text(packStatus(pack), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (job != null) AppProgress(job.fraction, Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp))
        }
        when {
            job != null -> job.fraction?.let { Text(formatPercent(it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            installed -> DangerButton(stringResource(R.string.pack_delete), onClick = { if (pack.sharing().size > 1) confirmDelete = true else delete() })
            else -> ActionButton(stringResource(R.string.pack_download_short), onClick = { CallService.download(context, pack); onSelect() }, icon = Icons.Rounded.Download)
        }
    }
    if (confirmDelete) {
        val languages = ListFormatter.getInstance(AppLanguage.ui(context)).format(packsByTitle(context, pack.sharing()).map { it.second })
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
    val language = packTitle(readiness.pack)
    val mode = stringResource(if (settings.autoTranscribe) R.string.settings_after_each_call else R.string.settings_when_you_ask)
    val state = if (readiness.packInstalled) language else stringResource(R.string.transcripts_summary_missing, language)
    return "$mode · $state"
}
