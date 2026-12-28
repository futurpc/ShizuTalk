@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.InputChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import app.shizutalk.data.Speaker
import app.shizutalk.search.AiSearch
import app.shizutalk.search.AskedKind
import app.shizutalk.search.AskedSearch
import app.shizutalk.search.CallDoc
import app.shizutalk.search.CallSearch
import app.shizutalk.search.FieldKind
import app.shizutalk.search.Hit
import app.shizutalk.search.Known
import app.shizutalk.search.NearRank
import app.shizutalk.search.Refusal
import app.shizutalk.search.SearchFilters
import app.shizutalk.search.SearchIndex
import app.shizutalk.search.TextNorm
import android.text.format.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import kotlin.math.roundToInt
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private enum class FilterDialog { CONTACT, LENGTH, DATE, CATEGORY }

private sealed interface Found {
    data object Pending : Found
    data object Start : Found
    data object None : Found
    data class Calls(val list: List<Pair<CallRecord, Hit>>) : Found
}

private sealed interface Shown {
    data object Pending : Shown
    data object Start : Shown
    data object None : Shown
    data object Looking : Shown
    data object Offer : Shown
    data class Failed(val why: Refusal) : Shown
    data class Calls(val list: List<Pair<CallRecord, Hit>>) : Shown
    data class Nearest(val list: List<Pair<CallRecord, Hit>>) : Shown
}

private fun shown(found: Found, closest: Closest): Shown = when (closest) {
    Closest.Off -> when (found) {
        Found.Pending -> Shown.Pending
        Found.Start -> Shown.Start
        Found.None -> Shown.None
        is Found.Calls -> Shown.Calls(found.list)
    }
    Closest.Offer -> Shown.Offer
    Closest.Looking -> Shown.Looking
    is Closest.Failed -> Shown.Failed(closest.why)
    is Closest.Calls -> if (closest.list.isEmpty()) Shown.None else Shown.Nearest(closest.list)
}

object SearchSession {
    val query = mutableStateOf("")
    val filters = mutableStateOf(SearchFilters())
    val asked = mutableStateOf(false)
    val ignored = mutableStateOf(emptySet<AskedKind>())
    @Volatile var answer: ClosestAnswer? = null

    fun start() {
        asked.value = false
        ignored.value = emptySet()
        answer = null
        query.value = ""
        filters.value = SearchFilters()
    }
}

@Composable
fun SearchScreen(
    calls: List<CallRecord>,
    folders: List<Folder>,
    onOpen: (String, Long?) -> Unit,
    onClose: () -> Unit,
) {
    var query by SearchSession.query
    var filters by SearchSession.filters
    var asked by SearchSession.asked
    var ignored by SearchSession.ignored
    var dialog by remember { mutableStateOf<FilterDialog?>(null) }
    var directionMenu by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (query.isEmpty() && !filters.active) focus.requestFocus() }

    val finished = remember(calls) { calls.filterNot { it.inProgress } }
    val docs by produceState<List<CallDoc>?>(initialValue = null, finished, folders) { value = SearchIndex.docs(finished, folders) }
    var searched by remember { mutableStateOf<Any?>(null) }
    val results by produceState<Found>(initialValue = Found.Pending, query, filters, docs) {
        val all = docs ?: return@produceState
        if (value != Found.Pending) delay(120)
        val found = withContext(Dispatchers.Default) {
            val byId = finished.associateBy { it.id }
            val allowed = all.filter { doc -> byId[doc.callId]?.let(filters::accepts) == true }
            val terms = TextNorm.terms(query)
            if (terms.isEmpty() && !filters.active) {
                Found.Start
            } else {
                allowed.filter { CallSearch.matches(it, terms) }
                    .map { byId.getValue(it.callId) to CallSearch.hit(it, terms) }
                    .sortedByDescending { it.first.startedAt }
                    .let { if (it.isEmpty()) Found.None else Found.Calls(it) }
            }
        }
        searched = query to filters
        value = found
    }

    val known = remember(asked, finished, folders) { if (asked) Known(finished, folders) else null }
    val request = remember(query, known, filters, ignored) {
        known?.let { AskedSearch.of(query, it, ignored + AskedSearch.setIn(filters)) } ?: AskedSearch(query)
    }
    val near = remember(request, filters) { if (asked) request.over(filters) else filters }
    val installed by AiSearch.installed.collectAsState()
    val everything = asked && installed && request.everything
    val answer by rememberClosest(finished, docs, request.text.takeIf { NearRank.asks(it) || request.kinds.isNotEmpty() && it.isNotEmpty() } ?: query, near, asked && !everything)
    val closest = answer
    val shown = remember(results, closest, everything, near, finished) {
        if (everything) {
            val list = finished.filter(near::accepts).sortedByDescending { it.startedAt }.map { it to CallSearch.hit(CallDoc(it.id, emptyList()), emptyList()) }
            if (list.isEmpty()) Shown.None else Shown.Calls(list)
        } else {
            shown(results, closest)
        }
    }

    when (dialog) {
        FilterDialog.CONTACT -> ContactDialog(finished, filters.contact, onPick = { filters = filters.copy(contact = it); dialog = null }, onDismiss = { dialog = null })
        FilterDialog.LENGTH -> LengthDialog(filters.minMs, filters.maxMs, onPick = { min, max -> filters = filters.copy(minMs = min, maxMs = max); dialog = null }, onDismiss = { dialog = null })
        FilterDialog.DATE -> DateDialog(filters.fromMs, filters.toMs, onPick = { from, to -> filters = filters.copy(fromMs = from, toMs = to); dialog = null }, onDismiss = { dialog = null })
        FilterDialog.CATEGORY -> CategoryDialog(folders, filters.category, onPick = { filters = filters.copy(category = it); dialog = null }, onDismiss = { dialog = null })
        null -> Unit
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClose) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.search_close))
            }
            Row(
                Modifier.weight(1f).height(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Symbols.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = {
                            val typed = it.take(200)
                            if (typed != query) {
                                asked = false
                                ignored = emptySet()
                            }
                            query = typed
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { keyboard?.hide() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                AiSearchButton(finished, query, asked, onAsk = { asked = it; ignored = emptySet(); if (it) keyboard?.hide() })
                if (query.isNotEmpty()) {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { asked = false; query = ""; focus.requestFocus() }) {
                        Icon(Symbols.Close, contentDescription = stringResource(R.string.search_clear), modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.padding(vertical = 4.dp),
        ) {
            items(request.kinds.toList(), key = { it }) { kind ->
                val label = when (kind) {
                    AskedKind.TIME -> dateLabel(request.filters.fromMs, request.filters.toMs)
                    AskedKind.LENGTH -> lengthLabel(request.filters.minMs, request.filters.maxMs)
                    AskedKind.DIRECTION -> stringResource(if (request.filters.direction == Direction.OUTGOING) R.string.filter_outgoing else R.string.filter_incoming)
                    AskedKind.CONTACT, AskedKind.CATEGORY, AskedKind.APP -> request.labels[kind]?.let(::isolate)
                }
                InputChip(
                    selected = true,
                    onClick = { ignored = ignored + kind },
                    label = { Text(label.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp)) },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
                    trailingIcon = {
                        Icon(
                            Symbols.Close,
                            contentDescription = stringResource(if (kind == AskedKind.TIME) R.string.ai_search_all_dates else R.string.rules_remove),
                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                        )
                    },
                    modifier = Modifier.animateItem(),
                )
            }
            item {
                val label = filters.contact?.let { key -> finished.firstOrNull { SearchFilters.contactKey(it) == key }?.title ?: key }
                SearchChip(label ?: stringResource(R.string.filter_contact), label != null, Symbols.Person) { dialog = FilterDialog.CONTACT }
            }
            item {
                val label = lengthLabel(filters.minMs, filters.maxMs)
                SearchChip(label ?: stringResource(R.string.filter_length), label != null, Symbols.Schedule) { dialog = FilterDialog.LENGTH }
            }
            item {
                val label = dateLabel(filters.fromMs, filters.toMs)
                SearchChip(label ?: stringResource(R.string.filter_date), label != null, Symbols.Calendar) { dialog = FilterDialog.DATE }
            }
            if (folders.isNotEmpty()) {
                item {
                    val label = filters.category?.let { id -> folders.firstOrNull { it.id == id }?.name }
                    SearchChip(label ?: stringResource(R.string.filter_category), label != null, Symbols.Label) { dialog = FilterDialog.CATEGORY }
                }
            }
            item {
                Box {
                    val label = when (filters.direction) {
                        Direction.INCOMING -> stringResource(R.string.filter_incoming)
                        Direction.OUTGOING -> stringResource(R.string.filter_outgoing)
                        else -> null
                    }
                    SearchChip(label ?: stringResource(R.string.filter_direction), label != null, if (filters.direction == Direction.OUTGOING) Symbols.CallMade else Symbols.CallReceived) { directionMenu = true }
                    DropdownMenu(expanded = directionMenu, onDismissRequest = { directionMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.filter_any)) }, onClick = { filters = filters.copy(direction = null); directionMenu = false })
                        DropdownMenuItem(text = { Text(stringResource(R.string.filter_incoming)) }, leadingIcon = { DirectionArrow(Direction.INCOMING) }, onClick = { filters = filters.copy(direction = Direction.INCOMING); directionMenu = false })
                        DropdownMenuItem(text = { Text(stringResource(R.string.filter_outgoing)) }, leadingIcon = { DirectionArrow(Direction.OUTGOING) }, onClick = { filters = filters.copy(direction = Direction.OUTGOING); directionMenu = false })
                    }
                }
            }
            if (filters.active) {
                item {
                    SearchChip(stringResource(R.string.filter_clear_all), false, Symbols.Close) { filters = SearchFilters() }
                }
            }
        }
        AiSearchStatus()
        val bottom = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
        val open = { call: CallRecord, hit: Hit ->
            keyboard?.hide()
            onOpen(call.id, hit.startMs.takeIf { hit.kind == FieldKind.TRANSCRIPT && it >= 0 })
        }
        val scroll = rememberLazyListState()
        val nearScroll = rememberLazyListState()
        val top = remember { arrayOfNulls<Any>(1) }
        SideEffect {
            if (top[0] != searched) {
                if (top[0] != null) scroll.requestScrollToItem(0)
                top[0] = searched
            }
        }
        val nearTop = remember { arrayOfNulls<Any>(1) }
        SideEffect {
            val now = Triple(query, near, asked)
            if (nearTop[0] != now) {
                if (nearTop[0] != null) nearScroll.requestScrollToItem(0)
                nearTop[0] = now
            }
        }
        AnimatedContent(targetState = shown, contentKey = { it::class }, label = "searchResults") { state ->
            when (state) {
                Shown.Pending -> Box(Modifier.fillMaxSize())
                Shown.Start -> SearchMessage(stringResource(R.string.search_start_title), stringResource(R.string.search_start_text), bottom) {
                    AiSearchOffer(finished)
                }
                Shown.None -> SearchMessage(stringResource(R.string.search_none), stringResource(R.string.search_none_text), bottom)
                is Shown.Failed -> SearchMessage(stringResource(R.string.ai_search_failed), refusalText(state.why), bottom)
                Shown.Offer -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottom)) {
                    AiSearchOffer(finished, onNotNow = { asked = false })
                }
                Shown.Looking -> ClosestLooking(Modifier.fillMaxSize())
                is Shown.Calls -> ResultList(pluralStringResource(R.plurals.search_count, state.list.size, state.list.size), state.list, scroll, bottom, open)
                is Shown.Nearest -> ResultList(stringResource(R.string.ai_search_closest), state.list, nearScroll, bottom, open)
            }
        }
    }
    }
}

@Composable
private fun ResultList(title: String, list: List<Pair<CallRecord, Hit>>, scroll: LazyListState, bottom: Dp, onOpen: (CallRecord, Hit) -> Unit) {
    val motion = MaterialTheme.motionScheme
    LazyColumn(
        state = scroll,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottom + 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header") {
            ResultsHeader(
                title,
                Modifier.animateItem(fadeInSpec = motion.defaultEffectsSpec(), placementSpec = motion.defaultSpatialSpec(), fadeOutSpec = motion.fastEffectsSpec()).padding(start = 8.dp, top = 8.dp, bottom = 4.dp),
            )
        }
        list.forEachIndexed { index, (call, hit) ->
            item(key = call.id) {
                ResultRow(
                    call, hit, animatedSegmentShape(segmentOf(index, list.size), instant = false),
                    Modifier.animateItem(fadeInSpec = motion.defaultEffectsSpec(), placementSpec = motion.defaultSpatialSpec(), fadeOutSpec = motion.fastEffectsSpec()),
                ) { onOpen(call, hit) }
            }
        }
    }
}

@Composable
private fun ResultsHeader(text: String, modifier: Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = modifier.semantics { heading() })
}

@Composable
private fun SearchChip(label: String, selected: Boolean, icon: ImageVector, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) },
    )
}

@Composable
private fun SearchMessage(title: String, text: String, bottom: Dp, extra: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottom)) {
        Column(
            Modifier.fillMaxWidth().padding(top = 56.dp, start = 32.dp, end = 32.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Symbols.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(32.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        extra()
    }
}

@Composable
private fun ResultRow(call: CallRecord, hit: Hit, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(isolate(call.title), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(formatDateTime(context, call.startedAt), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            DirectionArrow(call.direction, Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(formatDuration(call.durationMs), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            matchLabel(call, hit)?.let {
                Text(" · $it", style = MaterialTheme.typography.bodySmall, color = colors.primary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val text = hit.text.takeIf { it.isNotBlank() } ?: call.headline
        if (!text.isNullOrBlank()) {
            val highlighted = highlight(text, if (text == hit.text) hit.ranges else emptyList(), SpanStyle(background = colors.primaryContainer, color = colors.onPrimaryContainer, fontWeight = FontWeight.SemiBold))
            ContentDirection(isRtlContent(sequenceOf(text))) {
                Text(highlighted, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun matchLabel(call: CallRecord, hit: Hit): String? = when (hit.kind) {
    FieldKind.TRANSCRIPT -> when (hit.speaker) {
        Speaker.ME -> stringResource(R.string.match_transcript, stringResource(R.string.speaker_me), formatDuration(hit.startMs))
        Speaker.THEM -> stringResource(R.string.match_transcript, call.title, formatDuration(hit.startMs))
        else -> stringResource(R.string.match_transcript_at, formatDuration(hit.startMs))
    }
    FieldKind.SUMMARY -> stringResource(R.string.match_summary)
    FieldKind.DESCRIPTION -> stringResource(R.string.match_description)
    FieldKind.CATEGORY -> stringResource(R.string.match_category)
    FieldKind.TITLE -> stringResource(R.string.match_name)
    FieldKind.NUMBER -> stringResource(R.string.match_number)
    FieldKind.APP -> stringResource(R.string.app_call_title, call.appName ?: hit.text)
    null -> null
}

fun highlight(text: String, ranges: List<IntRange>, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text)
    ranges.forEach { r ->
        val start = r.first.coerceIn(0, text.length)
        val end = (r.last + 1).coerceIn(start, text.length)
        if (end > start) addStyle(style, start, end)
    }
}

@Composable
fun minutesLabel(minutes: Int): String = pluralStringResource(R.plurals.filter_minutes, minutes, minutes)

@Composable
fun lengthLabel(minMs: Long?, maxMs: Long?): String? {
    if (minMs == null && maxMs == null) return null
    val min = (minMs ?: 0L) / 60_000
    val max = maxMs?.let { it / 60_000 }
    val minText = minutesLabel(min.toInt())
    return when {
        max == null -> stringResource(R.string.filter_length_over, minText)
        min == 0L -> stringResource(R.string.filter_length_under, minutesLabel(max.toInt()))
        else -> stringResource(R.string.filter_length_range, minText, minutesLabel(max.toInt()))
    }
}

@Composable
private fun dateLabel(fromMs: Long?, toMs: Long?): String? {
    if (fromMs == null && toMs == null) return null
    val context = LocalContext.current
    val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    val from = fromMs?.let { DateUtils.formatDateTime(context, it, flags) }
    val to = toMs?.let { DateUtils.formatDateTime(context, it, flags) }
    return if (from != null && to != null && from != to) stringResource(R.string.filter_date_range, from, to) else from ?: to
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun ContactDialog(calls: List<CallRecord>, current: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val contacts = remember(calls) {
        calls.groupBy { SearchFilters.contactKey(it) }
            .map { (key, list) -> Triple(key, list.maxBy { it.startedAt }.title, list.size) }
            .sortedWith(compareByDescending<Triple<String, String, Int>> { it.third }.thenBy { it.second.lowercase() })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_contact)) },
        text = {
            Column(Modifier.selectableGroup().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                ChoiceRow(stringResource(R.string.filter_any), current == null) { onPick(null) }
                contacts.forEach { (key, title, _) -> ChoiceRow(title, current == key) { onPick(key) } }
            }
        },
        confirmButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
private fun CategoryDialog(folders: List<Folder>, current: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_category)) },
        text = {
            Column(Modifier.selectableGroup().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                ChoiceRow(stringResource(R.string.filter_any), current == null) { onPick(null) }
                folders.forEach { f -> ChoiceRow(f.name, current == f.id) { onPick(f.id) } }
            }
        },
        confirmButton = { DialogCancel(onClick = onDismiss) },
    )
}

const val OPEN_MINUTES = 60f

@Composable
private fun LengthDialog(minMs: Long?, maxMs: Long?, onPick: (Long?, Long?) -> Unit, onDismiss: () -> Unit) {
    var min by remember { mutableStateOf(minMs) }
    var max by remember { mutableStateOf(maxMs) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_length_title)) },
        text = { LengthSlider(min, max) { from, to -> min = from; max = to } },
        confirmButton = { DialogConfirm(stringResource(R.string.filter_apply), onClick = { onPick(min, max) }) },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
fun LengthSlider(minMs: Long?, maxMs: Long?, onChange: (Long?, Long?) -> Unit) {
    val haptics = LocalHapticFeedback.current
    var range by remember { mutableStateOf(((minMs ?: 0L) / 60_000f)..((maxMs?.let { it / 60_000 }?.toFloat()) ?: OPEN_MINUTES)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(lengthLabel(minMs, maxMs) ?: stringResource(R.string.filter_any), style = MaterialTheme.typography.titleMedium)
        RangeSlider(
            value = range,
            onValueChange = {
                val start = it.start.roundToInt()
                val end = it.endInclusive.roundToInt()
                if (start != range.start.roundToInt() || end != range.endInclusive.roundToInt()) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    onChange(if (start > 0) start * 60_000L else null, if (end < OPEN_MINUTES.toInt()) end * 60_000L + 59_999L else null)
                }
                range = it
            },
            valueRange = 0f..OPEN_MINUTES,
        )
        Row(Modifier.fillMaxWidth()) {
            Text(minutesLabel(0), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.filter_minutes_open), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DateDialog(fromMs: Long?, toMs: Long?, onPick: (Long?, Long?) -> Unit, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    fun utcMidnight(ms: Long?): Long? = ms?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
    val state = rememberDateRangePickerState(initialSelectedStartDateMillis = utcMidnight(fromMs), initialSelectedEndDateMillis = utcMidnight(toMs))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            DialogConfirm(stringResource(R.string.filter_apply), onClick = {
                fun localDay(utc: Long?): LocalDate? = utc?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                val start = localDay(state.selectedStartDateMillis)
                val end = localDay(state.selectedEndDateMillis) ?: start
                onPick(
                    start?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
                    end?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()?.minus(1),
                )
            })
        },
        dismissButton = { DialogCancel(onClick = { onPick(null, null) }, text = stringResource(R.string.filter_any)) },
    ) {
        DateRangePicker(state = state, title = null, modifier = Modifier.heightIn(max = 520.dp))
    }
}
