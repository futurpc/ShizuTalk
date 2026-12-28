package app.shizutalk.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.calls.Imports
import app.shizutalk.ui.AppProgress
import app.shizutalk.ui.DialogCancel

@Composable
fun ImportSection() {
    val context = LocalContext.current
    val progress by Imports.progress.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) Imports.start(context, uris)
    }
    Section(stringResource(R.string.import_section))
    Group {
        ClickRow(stringResource(R.string.import_title), stringResource(R.string.import_hint)) {
            if (!Imports.running) {
                Imports.dismiss()
                pick.launch(Imports.MIME_TYPES)
            }
        }
    }
    val p = progress ?: return
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!p.finished) {
            Text(stringResource(R.string.import_working, (p.done + 1).coerceAtMost(p.total), p.total), style = MaterialTheme.typography.bodyMedium)
            AppProgress(if (p.total == 0) null else p.done.toFloat() / p.total)
        } else {
            val parts = buildList {
                add(pluralStringResource(R.plurals.import_done, p.imported, p.imported))
                if (p.duplicates > 0) add(pluralStringResource(R.plurals.import_duplicates, p.duplicates, p.duplicates))
                if (p.tooLarge > 0) add(pluralStringResource(R.plurals.import_too_large, p.tooLarge, p.tooLarge))
                if (p.unsupported > 0) add(pluralStringResource(R.plurals.import_unsupported, p.unsupported, p.unsupported))
            }
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            DialogCancel(onClick = { Imports.dismiss() }, text = stringResource(R.string.import_ok))
        }
    }
}
