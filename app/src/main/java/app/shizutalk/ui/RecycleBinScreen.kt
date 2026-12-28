@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.RecycleBin
import app.shizutalk.data.Settings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecycleBinScreen(bin: List<CallRecord>, onBack: () -> Unit) {
    val context = LocalContext.current
    val days = remember { Settings.get(context).binDays }
    val now = remember(bin) { System.currentTimeMillis() }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    val selecting = selected.isNotEmpty()
    var forever by remember { mutableStateOf<List<String>?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }
    val ids = remember(bin) { bin.map { it.id }.toSet() }
    LaunchedEffect(ids) { selected = selected.filter { it in ids } }
    BackHandler(enabled = selecting) { selected = emptyList() }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    val listState = rememberLazyListState()
    val drag = rememberDragSelect(
        listState,
        order = remember(bin) { bin.map { it.id } },
        idOf = { it as? String },
        selection = { selected },
        onChange = { selected = it },
    )
    fun unlessHeld(action: () -> Unit) { if (!drag.longPressed) action() }

    forever?.let { list ->
        AlertDialog(
            onDismissRequest = { forever = null },
            title = { Text(pluralStringResource(R.plurals.delete_forever_title, list.size, list.size)) },
            text = { Text(stringResource(R.string.delete_forever_text)) },
            confirmButton = {
                DialogConfirm(stringResource(R.string.delete_forever), onClick = { list.forEach(CallStore::delete); selected = selected - list.toSet(); forever = null }, danger = true)
            },
            dismissButton = { DialogCancel(onClick = { forever = null }) },
        )
    }
    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(stringResource(R.string.empty_bin_title)) },
            text = { Text(stringResource(R.string.delete_forever_text)) },
            confirmButton = { DialogConfirm(stringResource(R.string.empty_bin), onClick = { CallStore.emptyBin(); confirmEmpty = false }, danger = true) },
            dismissButton = { DialogCancel(onClick = { confirmEmpty = false }) },
        )
    }

    Scaffold(
        topBar = {
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = selected.size.takeIf { it > 0 },
                contentKey = { it != null },
                transitionSpec = {
                    (fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { -it / 3 })
                        .togetherWith(fadeOut(motion.fastEffectsSpec()))
                },
                label = "binSelectionBar",
            ) { count ->
            if (count != null) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { selected = emptyList() }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.selection_clear)) }
                    },
                    title = {
                        AnimatedContent(
                            targetState = count,
                            transitionSpec = {
                                val up = targetState > initialState
                                (slideInVertically(motion.fastSpatialSpec()) { if (up) it else -it } + fadeIn(motion.fastEffectsSpec()))
                                    .togetherWith(slideOutVertically(motion.fastSpatialSpec()) { if (up) -it else it } + fadeOut(motion.fastEffectsSpec()))
                            },
                            label = "binSelectedCount",
                        ) { n -> Text(pluralStringResource(R.plurals.selected_count, n, n)) }
                    },
                    actions = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { selected = bin.map { it.id } }) { Icon(Icons.Rounded.SelectAll, contentDescription = stringResource(R.string.select_all)) }
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { CallStore.restore(selected); selected = emptyList() }) {
                            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = stringResource(R.string.restore))
                        }
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { forever = selected }) { Icon(Icons.Rounded.DeleteForever, contentDescription = stringResource(R.string.delete_forever), tint = MaterialTheme.colorScheme.error) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back)) }
                    },
                    title = { Text(stringResource(R.string.recycle_bin)) },
                    actions = {
                        if (bin.isNotEmpty()) DangerTextButton(stringResource(R.string.empty_bin), onClick = { confirmEmpty = true })
                    },
                )
            }
            }
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize().dragToSelect(drag),
        ) {
            item(key = "hint") {
                Text(
                    if (days > 0) stringResource(R.string.bin_hint, periodAfter(days)) else stringResource(R.string.bin_hint_never),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.listMotion(this).padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                )
            }
            if (bin.isEmpty()) {
                item(key = "empty") {
                    Column(
                        Modifier.listMotion(this).fillMaxWidth().padding(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(88.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                        }
                        Text(stringResource(R.string.bin_empty_title), style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
            itemsIndexed(bin, key = { _, it -> it.id }) { index, call ->
                BinRow(
                    call,
                    shape = animatedSegmentShape(segmentOf(index, bin.size), instant = false),
                    left = call.deletedAt?.let { RecycleBin.daysLeft(it, days, now) },
                    selected = call.id in selected,
                    onClick = { unlessHeld { if (selecting) toggle(call.id) } },
                    onLongClick = { toggle(call.id) },
                    onRestore = { unlessHeld { CallStore.restore(listOf(call.id)) } },
                    onDeleteForever = { unlessHeld { forever = listOf(call.id) } },
                    modifier = Modifier.listMotion(this),
                )
            }
        }
    }
}

@Composable
private fun BinRow(
    call: CallRecord,
    shape: Shape,
    left: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val background by animateColorAsState(if (selected) colors.secondaryContainer else colors.surfaceContainerLow, motion.defaultEffectsSpec(), label = "binRowColor")
    val avatar by animateColorAsState(if (selected) colors.primary else colors.surfaceContainerHigh, motion.defaultEffectsSpec(), label = "binAvatarColor")
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .clickable(onClick = onClick)
            .semantics { this.onLongClick(action = { onLongClick(); true }) }
            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(AvatarSize).clip(CircleShape).background(avatar)) {
            AnimatedContent(
                targetState = selected,
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    (scaleIn(motion.fastSpatialSpec(), initialScale = 0.4f) + fadeIn(motion.fastEffectsSpec()))
                        .togetherWith(scaleOut(motion.fastSpatialSpec(), targetScale = 0.4f) + fadeOut(motion.fastEffectsSpec()))
                },
                label = "binAvatarContent",
            ) { isSelected ->
                if (isSelected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(22.dp))
                } else {
                    CallAvatar(call, colors.onSurfaceVariant, iconSize = 22.dp)
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(isolate(call.title), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CallHeadline(call)
            Text(
                DateUtils.formatDateTime(context, call.startedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    left == null -> stringResource(R.string.bin_kept)
                    left == 0 -> stringResource(R.string.bin_today)
                    else -> pluralStringResource(R.plurals.bin_days_left, left, left)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        TextButton(onClick = onRestore) { Text(stringResource(R.string.restore)) }
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onDeleteForever) {
            Icon(Icons.Rounded.DeleteForever, contentDescription = stringResource(R.string.delete_forever), tint = MaterialTheme.colorScheme.error)
        }
    }
}
