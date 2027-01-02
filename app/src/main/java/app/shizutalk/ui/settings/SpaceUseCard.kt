package app.shizutalk.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallStore
import app.shizutalk.data.SpaceKind
import app.shizutalk.data.SpaceUse
import app.shizutalk.search.AiSearch
import app.shizutalk.ui.formatSize
import app.shizutalk.work.Jobs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val SETTLE_MS = 500L
@Volatile private var measured: SpaceUse? = null

@Composable
fun rememberSpaceUse(): SpaceUse? {
    val context = LocalContext.current.applicationContext
    val calls by CallStore.calls.collectAsState()
    val bin by CallStore.bin.collectAsState()
    val installed by AiSearch.installed.collectAsState()
    val jobs by Jobs.running.collectAsState()
    val use by produceState(measured, calls, bin, installed, jobs.keys) {
        if (value != null) delay(SETTLE_MS)
        val now = withContext(Dispatchers.IO) {
            try {
                SpaceUse.measure(context, calls, bin) { ensureActive() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        } ?: return@produceState
        measured = now
        value = now
    }
    return use
}

@Composable
private fun SpaceKind.color(): Color {
    val dark = isSystemInDarkTheme()
    return when (this) {
        SpaceKind.CALLS -> if (dark) Color(0xFF338CED) else Color(0xFF257DE0)
        SpaceKind.SEARCH -> if (dark) Color(0xFFE76624) else Color(0xFFF47230)
        SpaceKind.TRANSCRIPTS -> if (dark) Color(0xFF00A888) else Color(0xFF00B894)
        SpaceKind.SUMMARIES -> if (dark) Color(0xFF9887EF) else Color(0xFF6A4CE2)
        SpaceKind.BIN -> if (dark) Color(0xFFD28E05) else Color(0xFFF2A600)
        SpaceKind.OTHER -> MaterialTheme.colorScheme.outline
    }
}

@Composable
private fun SpaceKind.label(calls: Int): String = when (this) {
    SpaceKind.CALLS -> pluralStringResource(R.plurals.folder_calls, calls, calls)
    SpaceKind.SEARCH -> stringResource(R.string.ai_search_title)
    SpaceKind.TRANSCRIPTS -> stringResource(R.string.space_transcript_models)
    SpaceKind.SUMMARIES -> stringResource(R.string.space_summary_models)
    SpaceKind.BIN -> stringResource(R.string.recycle_bin)
    SpaceKind.OTHER -> stringResource(R.string.space_other)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpaceUseCard(use: SpaceUse?, calls: Int) {
    val title = stringResource(R.string.storage_used)
    Column(
        Modifier.tile().settingAnchor(title).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(use?.let { formatSize(it.total) } ?: stringResource(R.string.check_running), style = MaterialTheme.typography.headlineMedium)
        }
        Row(
            Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val shares = use?.shares().orEmpty()
            if (shares.isEmpty()) Box(Modifier.weight(1f).height(16.dp).background(MaterialTheme.colorScheme.surfaceVariant))
            shares.forEach { (kind, share) -> Box(Modifier.weight(share).height(16.dp).background(kind.color(), RoundedCornerShape(2.dp))) }
        }
        if (use != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                use.parts.forEach { (kind, bytes) ->
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(kind.color(), CircleShape))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(kind.label(calls), style = MaterialTheme.typography.bodyMedium)
                            if (kind == SpaceKind.SEARCH) {
                                Text(stringResource(R.string.ai_search_short), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(formatSize(bytes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
