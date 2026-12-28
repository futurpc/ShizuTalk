@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import android.content.Context
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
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

fun packTitle(context: Context, pack: SpeechPack): String {
    val ui = AppLanguage.ui(context)
    return when {
        pack.isMultilingual -> context.resources.getQuantityString(R.plurals.pack_multilingual_long, pack.langs.size, pack.langs.size)
        pack.isSingleLanguage -> SpeechPack.displayName(pack.langs[0], ui)
        else -> context.getString(R.string.pack_two_languages, SpeechPack.displayName(pack.langs[0], ui), SpeechPack.displayName(pack.langs[1], ui))
    }
}

fun packMissingText(context: Context, pack: SpeechPack): String {
    val name = if (pack.isMultilingual) context.getString(R.string.pack_multilingual) else packTitle(context, pack)
    return context.getString(R.string.warning_speech, name)
}

@Composable
fun LanguagePickerDialog(current: SpeechPack, onPick: (SpeechPack) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<SpeechPack?>(null) }
    info?.let { LanguagesInfoDialog(it) { info = null } }
    val packs = listOf(current) + SpeechPack.ordered(LocalLocale.current.platformLocale).filter { it != current }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language_pick_title)) },
        text = {
            Column(Modifier.selectableGroup().heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                packs.forEach { pack ->
                    val fits = Speech.fits(context, pack)
                    ChoiceRow(
                        selected = pack == current,
                        enabled = fits,
                        onClick = { onPick(pack) },
                        trailing = if (pack.isMultilingual) ({ LanguagesInfoButton { info = pack } }) else null,
                    ) {
                        Text(packTitle(pack), style = MaterialTheme.typography.titleMedium)
                        Text(
                            when {
                                !fits -> stringResource(R.string.pack_too_big)
                                Speech.hasUpdate(context, pack) -> stringResource(R.string.pack_update_available, formatBytes(pack.bytes()))
                                Speech.isInstalled(context, pack) -> stringResource(R.string.pack_installed, formatBytes(pack.bytes()))
                                else -> stringResource(R.string.pack_size, formatBytes(pack.bytes()))
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = { DialogConfirm(stringResource(R.string.done), onClick = onDismiss) },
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
fun LanguagesInfoButton(onClick: () -> Unit) {
    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.languages_info), modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun LanguagesInfoDialog(pack: SpeechPack, onDismiss: () -> Unit) {
    val ui = AppLanguage.ui(LocalContext.current)
    val names = remember(pack, ui) {
        val collator = Collator.getInstance(ui)
        pack.langs.map { SpeechPack.displayName(it, ui) }.sortedWith { a, b -> collator.compare(a, b) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.languages_title, names.size, names.size)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                names.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth()) {
                        pair.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f)) }
                        if (pair.size == 1) Text("", modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = { DialogConfirm(stringResource(R.string.done), onClick = onDismiss) },
    )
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
