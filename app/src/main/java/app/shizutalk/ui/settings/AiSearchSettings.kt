package app.shizutalk.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.search.AiSearch
import app.shizutalk.search.SearchModel
import app.shizutalk.ui.ActionButton
import app.shizutalk.ui.AppProgress
import app.shizutalk.ui.DangerButton
import app.shizutalk.ui.DialogCancel
import app.shizutalk.ui.formatBytes
import app.shizutalk.ui.preparingText
import app.shizutalk.ui.withPercent
import app.shizutalk.work.CallService
import app.shizutalk.work.Jobs

@Composable
fun AiSearchPage(job: Jobs.Progress?) {
    val settings = observedSettings()
    val installed by AiSearch.installed.collectAsState()
    LaunchedEffect(Unit) { AiSearch.wake() }
    Group {
        SwitchRow(stringResource(R.string.ai_search_title), stringResource(R.string.ai_search_hint), installed && settings.aiSearch, enabled = installed) {
            settings.aiSearch = it
        }
        SearchModelRow(job, installed, settings.aiSearch)
    }
    Note(stringResource(R.string.ai_search_model_note))
}

@Composable
private fun SearchModelRow(job: Jobs.Progress?, installed: Boolean, on: Boolean) {
    val context = LocalContext.current
    val preparing by AiSearch.progress.collectAsState()
    val title = stringResource(R.string.ai_search_model)
    val progress = preparing.takeIf { installed && on }
    Column(Modifier.tile().settingAnchor(title).heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        job != null -> withPercent(context, job.label, job.fraction)
                        installed -> stringResource(R.string.pack_installed, formatBytes(SearchModel.bytes))
                        else -> stringResource(R.string.pack_size, formatBytes(SearchModel.bytes))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (progress != null) Text(preparingText(progress), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                job != null -> DialogCancel(onClick = { CallService.cancelModelDownload(SearchModel) })
                installed -> DangerButton(stringResource(R.string.pack_delete), onClick = { AiSearch.remove() })
                else -> ActionButton(stringResource(R.string.pack_download_short), onClick = { AiSearch.download() }, icon = Icons.Rounded.Download)
            }
        }
        if (job != null) AppProgress(job.fraction, Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp))
        else if (progress != null) AppProgress(progress.fraction, Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp))
    }
}

@Composable
fun aiSearchSummary(): String {
    val settings = observedSettings()
    val installed by AiSearch.installed.collectAsState()
    val preparing by AiSearch.progress.collectAsState()
    val jobs by Jobs.running.collectAsState()
    val job = jobs[SearchModel.jobKey]
    val progress = preparing
    val state = when {
        job != null -> return withPercent(LocalContext.current, job.label, job.fraction)
        !installed -> stringResource(R.string.ai_search_none)
        !settings.aiSearch -> stringResource(R.string.ai_search_off)
        progress != null -> return preparingText(progress)
        else -> stringResource(R.string.ai_search_on)
    }
    return stringResource(R.string.ai_search_short) + " · " + state
}
