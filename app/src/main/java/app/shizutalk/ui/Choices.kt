@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import android.content.Context
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.data.Period
import app.shizutalk.data.RecordMode
import app.shizutalk.data.SwipeAction
import app.shizutalk.transcription.Speech
import app.shizutalk.transcription.SpeechPack
import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun RecordMode.hint(): Int = when (this) {
    RecordMode.ALL -> R.string.record_all_hint
    RecordMode.UNKNOWN -> R.string.record_unknown_hint
    RecordMode.HIDDEN -> R.string.record_hidden_hint
    RecordMode.MANUAL -> R.string.record_manual_hint
    RecordMode.SOME -> R.string.record_some_hint
}

fun SwipeAction.choice(): Int = when (this) {
    SwipeAction.DELETE -> R.string.delete
    SwipeAction.PIN -> R.string.swipe_pin
    SwipeAction.BACKUP -> R.string.swipe_backup
    SwipeAction.SHARE -> R.string.share
    SwipeAction.OFF -> R.string.swipe_off
}

@Composable
fun SwipeActionDialog(title: String, current: SwipeAction, backupOn: Boolean, onPick: (SwipeAction) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SwipeAction.entries.forEach { action ->
                    val available = action != SwipeAction.BACKUP || backupOn
                    ChoiceRow(selected = action == current, enabled = available, onClick = { onPick(action) }) {
                        Text(stringResource(action.choice()), style = MaterialTheme.typography.titleMedium)
                        if (!available) {
                            Text(stringResource(R.string.swipe_backup_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
fun packTitle(pack: SpeechPack): String {
    val context = LocalContext.current
    val ui = AppLanguage.ui(context)
    return remember(pack, ui) { packTitle(context, pack) }
}

fun packTitle(context: Context, pack: SpeechPack): String = pack.title(AppLanguage.ui(context))

fun packMissingText(context: Context, pack: SpeechPack): String =
    context.getString(R.string.warning_speech, packTitle(context, pack))

@Composable
fun packStatus(pack: SpeechPack): String {
    val size = formatBytes(pack.bytes())
    return stringResource(if (Speech.isInstalled(LocalContext.current, pack)) R.string.pack_installed else R.string.pack_size, size)
}

fun packsForPhone(context: Context): List<SpeechPack> =
    AppLanguage.phoneLocales(context).mapNotNull { SpeechPack.exact(it) }.distinct()

fun packsByTitle(context: Context, packs: List<SpeechPack> = SpeechPack.entries): List<Pair<SpeechPack, String>> {
    val collator = Collator.getInstance(AppLanguage.ui(context))
    return packs.map { it to packTitle(context, it) }.sortedWith { a, b -> collator.compare(a.second, b.second) }
}

private fun searchKeys(pack: SpeechPack, title: String): String {
    val own = Locale.forLanguageTag(pack.id)
    return plain(title + "\n" + pack.title(own) + "\n" + pack.title(Locale.ENGLISH))
}

private val marks = Regex("\\p{Mn}+")

private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT)

@Composable
fun LanguagePickerDialog(current: SpeechPack, onPick: (SpeechPack) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val ui = AppLanguage.ui(context)
    var query by rememberSaveable { mutableStateOf("") }
    val all = remember(ui) {
        val first = (listOf(current) + packsForPhone(context)).distinct()
        val titled = packsByTitle(context)
        first.map { it to packTitle(context, it) } + titled.filter { it.first !in first }
    }
    val keys by produceState(emptyMap<SpeechPack, String>(), all) {
        value = withContext(Dispatchers.Default) { all.associate { (pack, title) -> pack to searchKeys(pack, title) } }
    }
    val wanted = plain(query.trim())
    val shown = if (wanted.isEmpty()) all else all.filter { (pack, title) -> wanted in (keys[pack] ?: plain(title)) }
    val list = rememberLazyListState()
    LaunchedEffect(wanted) { list.scrollToItem(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language_pick_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.language_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (shown.isEmpty()) {
                    Text(stringResource(R.string.language_none), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 16.dp))
                }
                LazyColumn(Modifier.selectableGroup().heightIn(max = 400.dp), state = list, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(shown, key = { it.first.id }) { (pack, title) ->
                        ChoiceRow(selected = pack == current, enabled = true, onClick = { onPick(pack) }) {
                            Text(title, style = MaterialTheme.typography.titleMedium)
                            Text(packStatus(pack), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
fun AppLanguageDialog(selected: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val device = remember { AppLanguage.device(context) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selected - 1).coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_language)) },
        text = {
            Box {
                LazyColumn(Modifier.selectableGroup(), state = list, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item {
                        ChoiceRow(selected = selected < 0, enabled = true, onClick = { onPick(-1) }) {
                            Text(stringResource(R.string.language_system), style = MaterialTheme.typography.titleMedium)
                            Text(nativeName(device), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    itemsIndexed(AppLanguage.languages) { i, language ->
                        ChoiceRow(selected = i == selected, enabled = true, onClick = { onPick(i) }) {
                            Text(nativeName(language), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                if (list.canScrollBackward) HorizontalDivider(Modifier.align(Alignment.TopCenter))
                if (list.canScrollForward) HorizontalDivider(Modifier.align(Alignment.BottomCenter))
            }
        },
        confirmButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
private fun nativeName(language: AppLanguage.Language): AnnotatedString {
    val name = stringResource(language.name)
    return remember(name, language.tag) {
        buildAnnotatedString { withStyle(SpanStyle(localeList = LocaleList(language.tag))) { append(name) } }
    }
}

@Composable
internal fun ChoiceRow(
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.weight(1f).padding(start = 12.dp)) { content() }
        trailing?.invoke()
    }
}

@Composable
fun periodLabel(days: Int): String {
    if (days <= 0) return stringResource(R.string.auto_delete_never)
    val locale = AppLanguage.ui(LocalContext.current)
    return periodAfter(days).replaceFirstChar { it.titlecase(locale) }
}

@Composable
fun periodAfter(days: Int): String {
    val amount = Period.amountOf(days)
    return when (Period.unitOf(days)) {
        Period.YEAR -> pluralStringResource(R.plurals.period_after_years, amount, amount)
        Period.MONTH -> pluralStringResource(R.plurals.period_after_months, amount, amount)
        Period.WEEK -> pluralStringResource(R.plurals.period_after_weeks, amount, amount)
        else -> pluralStringResource(R.plurals.period_after_days, amount, amount)
    }
}

@Composable
fun periodFor(days: Int): String {
    val amount = Period.amountOf(days)
    return when (Period.unitOf(days)) {
        Period.YEAR -> pluralStringResource(R.plurals.period_for_years, amount, amount)
        Period.MONTH -> pluralStringResource(R.plurals.period_for_months, amount, amount)
        Period.WEEK -> pluralStringResource(R.plurals.period_for_weeks, amount, amount)
        else -> pluralStringResource(R.plurals.period_for_days, amount, amount)
    }
}

private val PRESETS = listOf(0, 7, 30, 90, 365)

@Composable
fun AutoDeleteDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit, title: String = stringResource(R.string.auto_delete_title)) {
    var custom by remember { mutableStateOf(current !in PRESETS) }
    var unit by remember { mutableStateOf(Period.unitOf(current)) }
    var amount by remember { mutableStateOf(if (current !in PRESETS) Period.amountOf(current).toString() else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PRESETS.forEach { days ->
                    ChoiceRow(selected = !custom && current == days, enabled = true, onClick = { onPick(days) }) {
                        Text(periodLabel(days), style = MaterialTheme.typography.titleMedium)
                    }
                }
                ChoiceRow(selected = custom, enabled = true, onClick = { custom = true }) {
                    Text(stringResource(R.string.auto_delete_custom), style = MaterialTheme.typography.titleMedium)
                }
                if (custom) {
                    val units = listOf(Period.DAY to R.string.unit_days, Period.WEEK to R.string.unit_weeks, Period.MONTH to R.string.unit_months, Period.YEAR to R.string.unit_years)
                    var unitMenu by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { v -> amount = v.filter { it.isDigit() }.take(4) },
                            label = { Text(stringResource(R.string.auto_delete_amount)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        ExposedDropdownMenuBox(expanded = unitMenu, onExpandedChange = { unitMenu = it }, modifier = Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = stringResource(units.first { it.first == unit }.second),
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text(stringResource(R.string.auto_delete_unit)) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitMenu) },
                                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                            )
                            ExposedDropdownMenu(expanded = unitMenu, onDismissRequest = { unitMenu = false }) {
                                units.forEach { (u, label) ->
                                    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { unit = u; unitMenu = false })
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            DialogConfirm(
                stringResource(R.string.done),
                onClick = { if (custom) amount.toIntOrNull()?.let { Period.days(it, unit) }?.let(onPick) else onDismiss() },
                enabled = !custom || (amount.toIntOrNull() ?: 0) > 0,
            )
        },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}
