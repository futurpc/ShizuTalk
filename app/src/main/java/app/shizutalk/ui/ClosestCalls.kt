@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.JobState
import app.shizutalk.data.Settings
import app.shizutalk.search.AiSearch
import app.shizutalk.search.Answer
import app.shizutalk.search.CallDoc
import app.shizutalk.search.CallSearch
import app.shizutalk.search.Hit
import app.shizutalk.search.NearRank
import app.shizutalk.search.Refusal
import app.shizutalk.search.SearchFilters
import app.shizutalk.search.SearchModel
import app.shizutalk.search.TextNorm
import app.shizutalk.work.CallService
import app.shizutalk.work.Foreground
import app.shizutalk.work.Jobs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

private const val STALE_MS = 250L
private const val REFRESH_CALLS = 20
private const val AGAIN_MS = 3_000L
private const val RELOAD_MS = 15_000L

sealed interface Closest {
    data object Off : Closest
    data object Offer : Closest
    data object Looking : Closest
    data class Failed(val why: Refusal) : Closest
    data class Calls(val list: List<Pair<CallRecord, Hit>>) : Closest
}

class ClosestAnswer(val query: String, val filters: SearchFilters, val hits: List<Hit>) {
    fun answers(query: String, filters: SearchFilters): Boolean = this.query == query && this.filters == filters
}

fun closestOf(hits: List<Hit>, calls: List<CallRecord>, preparing: Boolean): Closest {
    val byId = calls.associateBy { it.id }
    val list = hits.mapNotNull { hit -> byId[hit.callId]?.let { it to hit } }
    return if (list.isEmpty() && preparing) Closest.Looking else Closest.Calls(list)
}

@Composable
fun rememberClosest(calls: List<CallRecord>, docs: List<CallDoc>?, query: String, filters: SearchFilters, asked: Boolean): State<Closest> {
    val installed by AiSearch.installed.collectAsState()
    val version by AiSearch.version.collectAsState()
    val paused by AiSearch.paused.collectAsState()
    val jobs by Jobs.running.collectAsState()
    val downloading = SearchModel.jobKey in jobs
    val step by remember { AiSearch.progress.map { it?.run { done / REFRESH_CALLS } }.distinctUntilChanged() }.collectAsState(null)
    LaunchedEffect(Unit) { AiSearch.wake() }
    fun last() = SearchSession.answer?.takeIf { it.answers(query, filters) }
    fun preparing() = AiSearch.progress.value != null
    return produceState(
        if (asked) last()?.let { closestOf(it.hits, calls, preparing()) } ?: Closest.Looking else Closest.Off,
        calls, docs, query, filters, asked, installed, downloading, version, paused, step,
    ) {
        if (!asked) {
            value = Closest.Off
            return@produceState
        }
        if (!installed) {
            value = if (downloading) Closest.Looking else Closest.Offer
            return@produceState
        }
        val allowed = calls.filter(filters::accepts)
        val words = docs ?: return@produceState
        fun ask() = async(Dispatchers.Default) {
            val terms = TextNorm.terms(query)
            val ids = allowed.map { it.id }.toSet()
            val matches = if (terms.isEmpty()) emptyList() else words.filter { it.callId in ids && CallSearch.matches(it, terms) }.map { CallSearch.hit(it, terms) }
            AiSearch.closest(query, allowed, matches.associateBy { it.callId })
        }
        var answer = ask()
        if (last() == null && withTimeoutOrNull(STALE_MS) { answer.join() } == null) value = Closest.Looking
        var wait = AGAIN_MS
        while (true) {
            when (val now = answer.await()) {
                is Answer.Found -> {
                    SearchSession.answer = ClosestAnswer(query, filters, now.hits)
                    value = closestOf(now.hits, calls, preparing())
                    break
                }
                is Answer.Refused -> {
                    value = last()?.let { closestOf(it.hits, calls, preparing()) } ?: Closest.Failed(now.why)
                    wait = if (now.why == Refusal.MODEL) RELOAD_MS else AGAIN_MS
                }
            }
            do delay(wait) while (!Foreground.resumed)
            answer = ask()
        }
    }
}

@Composable
fun refusalText(why: Refusal): String = stringResource(
    when (why) {
        Refusal.BUSY -> R.string.ai_search_busy_text
        Refusal.MEMORY -> R.string.ai_search_memory_text
        Refusal.MODEL -> R.string.ai_search_model_text
        Refusal.STOPPED -> R.string.ai_search_failed_text
    },
)

@Composable
fun AiSearchButton(calls: List<CallRecord>, query: String, asked: Boolean, onAsk: (Boolean) -> Unit) {
    val settings = Settings.get(LocalContext.current)
    val on = settings.version.collectAsState().value.let { settings.aiSearch }
    val installed by AiSearch.installed.collectAsState()
    val ready = NearRank.asks(query)
    if (!asked && !(ready && if (installed) on else canOffer(calls))) return
    FilledTonalIconToggleButton(checked = asked, onCheckedChange = onAsk, shapes = IconButtonDefaults.toggleableShapes()) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.ai_search_title), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun canOffer(calls: List<CallRecord>): Boolean {
    val settings = Settings.get(LocalContext.current)
    val done = settings.version.collectAsState().value.let { settings.aiSearchOfferDone }
    val jobs by Jobs.running.collectAsState()
    return !done && SearchModel.jobKey !in jobs && calls.any { it.transcript == JobState.DONE }
}

@Composable
fun preparingText(progress: AiSearch.Progress): String =
    pluralStringResource(R.plurals.ai_search_preparing, progress.total, progress.done, progress.total)

@Composable
fun ClosestLooking(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.ai_search_closest)
    Box(modifier.fillMaxWidth().padding(top = 56.dp), contentAlignment = Alignment.TopCenter) {
        LoadingIndicator(Modifier.size(72.dp).semantics { contentDescription = label })
    }
}

private data class SearchStatus(val text: String, val fraction: Float?, val downloading: Boolean)

@Composable
private fun searchStatus(): SearchStatus? {
    val context = LocalContext.current
    val settings = Settings.get(context)
    val on = settings.version.collectAsState().value.let { settings.aiSearch }
    val jobs by Jobs.running.collectAsState()
    val installed by AiSearch.installed.collectAsState()
    val preparing by AiSearch.progress.collectAsState()
    val job = jobs[SearchModel.jobKey]
    if (job != null) return SearchStatus(withPercent(context, job.label, job.fraction), job.fraction, true)
    return preparing.takeIf { installed && on }?.let { SearchStatus(preparingText(it), it.fraction, false) }
}

@Composable
fun AiSearchStatus(modifier: Modifier = Modifier) {
    val now = searchStatus()
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = now != null,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        modifier = modifier,
    ) {
        val status = last ?: return@AnimatedVisibility
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(stringResource(R.string.ai_search_title), style = MaterialTheme.typography.titleMedium)
                        Text(status.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (status.downloading) DialogCancel(onClick = { CallService.cancelModelDownload(SearchModel) })
                }
                AppProgress(status.fraction)
            }
        }
    }
}

@Composable
fun AiSearchOffer(calls: List<CallRecord>, modifier: Modifier = Modifier, onNotNow: () -> Unit = {}) {
    val settings = Settings.get(LocalContext.current)
    val installed by AiSearch.installed.collectAsState()
    if (installed || !canOffer(calls)) return
    Card(
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.ai_search_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(R.string.ai_search_offer, formatBytes(SearchModel.bytes)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                DialogCancel(onClick = { settings.aiSearchOfferDone = true; onNotNow() }, text = stringResource(R.string.drive_not_now))
                ActionButton(stringResource(R.string.pack_download_short), onClick = {
                    AiSearch.download()
                }, icon = Icons.Rounded.Download)
            }
        }
    }
}
