@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui.settings

import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.Icons
import app.shizutalk.ui.DangerButton
import app.shizutalk.ui.ActionButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import app.shizutalk.ui.AppProgress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.summary.LocalModel
import app.shizutalk.summary.SummaryEngine
import app.shizutalk.summary.SummaryModel
import app.shizutalk.summary.Summarizer
import app.shizutalk.ui.formatBytes
import app.shizutalk.ui.formatPercent
import app.shizutalk.work.CallService
import app.shizutalk.work.Jobs

@Composable
fun SummariesPage(jobs: Map<String, Jobs.Progress>, onChanged: () -> Unit) {
    val context = LocalContext.current
    val settings = observedSettings()
    var nano by remember { mutableStateOf<Summarizer.Availability?>(null) }
    LaunchedEffect(Unit) { nano = Summarizer.availability() }
    var tick by remember { mutableStateOf(0) }
    val hasNano = nano != Summarizer.Availability.UNAVAILABLE
    @Suppress("UNUSED_EXPRESSION") tick
    val inUse = LocalModel.inUse(context).takeIf { SummaryEngine.local(!hasNano, settings.useNano, it != null) }
    val byNano = hasNano && inUse == null
    Group {
        SwitchRow(
            stringResource(R.string.auto_summarize),
            stringResource(if (byNano) R.string.auto_summarize_hint else R.string.auto_summarize_local_hint),
            settings.autoSummarize,
        ) {
            settings.autoSummarize = it
            onChanged()
        }
    }
    Section(stringResource(R.string.local_model_title))
    Group {
        if (hasNano) {
            ChoiceRow(
                stringResource(R.string.nano_title),
                stringResource(R.string.nano_hint),
                stringResource(
                    when (nano) {
                        Summarizer.Availability.AVAILABLE -> R.string.nano_available
                        Summarizer.Availability.DOWNLOADABLE, Summarizer.Availability.DOWNLOADING -> R.string.nano_downloadable
                        else -> R.string.nano_checking
                    },
                ),
                selected = byNano, enabled = true, job = null,
                onSelect = {
                    settings.useNano = true
                    onChanged()
                },
            )
        }
        SummaryModel.entries.forEach { model ->
            ModelRow(model, installed = LocalModel.isInstalled(context, model), selected = model == inUse, job = jobs[model.jobKey], onSelect = {
                settings.summaryModel = model
                if (hasNano) settings.useNano = false
                onChanged()
            }, onDelete = {
                LocalModel.delete(context, model)
                tick++
                onChanged()
            })
        }
    }
    Note(stringResource(if (hasNano) R.string.local_model_choice_hint else R.string.local_model_hint))
}

@Composable
private fun ModelRow(model: SummaryModel, installed: Boolean, selected: Boolean, job: Jobs.Progress?, onSelect: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    ChoiceRow(
        stringResource(model.title),
        stringResource(model.hint),
        stringResource(if (installed) R.string.pack_installed else R.string.pack_size, formatBytes(model.bytes)),
        selected, enabled = installed, job, onSelect,
    ) {
        when {
            job != null -> job.fraction?.let { Text(formatPercent(it), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            installed -> DangerButton(stringResource(R.string.pack_delete), onClick = onDelete)
            else -> ActionButton(stringResource(R.string.pack_download_short), onClick = { onSelect(); CallService.downloadModel(context, model) }, icon = Icons.Rounded.Download)
        }
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    hint: String,
    status: String,
    selected: Boolean,
    enabled: Boolean,
    job: Jobs.Progress?,
    onSelect: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.tile().selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (job != null) AppProgress(job.fraction, Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        trailing()
    }
}

@Composable
fun summariesSummary(nano: Summarizer.Availability?): String {
    val settings = observedSettings()
    val context = LocalContext.current
    if (!settings.autoSummarize) return stringResource(R.string.settings_when_you_ask)
    val model = LocalModel.inUse(context)
    val engine = when {
        SummaryEngine.local(context, nano) -> stringResource(model?.title ?: R.string.summaries_summary_needs_model)
        nano == null -> null
        else -> stringResource(R.string.nano_title)
    }
    val mode = stringResource(R.string.settings_after_each_call)
    return if (engine == null) mode else "$mode · $engine"
}
