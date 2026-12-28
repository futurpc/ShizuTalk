package app.shizutalk.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsPickerSessionContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.shizutalk.R
import app.shizutalk.calls.CallApps
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.CategoryRule
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import app.shizutalk.data.FolderContact
import app.shizutalk.data.FolderRules
import app.shizutalk.data.SaidWords
import app.shizutalk.ui.settings.rememberCallApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CategoryRulesDialog(folder: Folder, calls: List<CallRecord>, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val earlier by produceState(emptyList<String>(), folder, calls) {
        value = withContext(Dispatchers.IO) { FolderRules.earlier(calls, folder, CallStore::sameNumber, CallStore::transcript) }
    }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    editing?.let { text ->
        val old = remember(text) { if (text.isEmpty()) null else CallStore.json.decodeFromString<CategoryRule>(text) }
        CategoryRuleDialog(old, calls, onSave = { rule ->
            editing = null
            scope.launch(Dispatchers.IO) { runCatching { CallStore.setRule(folder.id, old, rule) } }
        }, onDismiss = { editing = null })
        return
    }
    var removing by remember { mutableStateOf<CategoryRule?>(null) }
    fun remove(rule: CategoryRule) {
        scope.launch(Dispatchers.IO) { runCatching { CallStore.setRule(folder.id, rule, CategoryRule()) } }
    }
    removing?.let { rule ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.category_rule_remove_title)) },
            text = { Text(rule.people.joinToString(", ") { nameOf(it) }, modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { DialogConfirm(stringResource(R.string.rules_remove), onClick = { removing = null; remove(rule) }, danger = true) },
            dismissButton = { DialogCancel(onClick = { removing = null }) },
        )
        return
    }
    val rules = remember(folder) { FolderRules.rulesOf(folder) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(isolate(folder.name)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.category_rules_text))
                if (rules.isNotEmpty()) {
                    Column {
                        rules.forEach { rule ->
                            RuleRow(rule, onEdit = { editing = CallStore.json.encodeToString(CategoryRule.serializer(), rule) }) {
                                if (rule.people.size > 1) removing = rule else remove(rule)
                            }
                        }
                    }
                }
                ActionButton(stringResource(R.string.category_add_rule), onClick = { editing = "" }, icon = Icons.Rounded.FilterList)
                if (earlier.isNotEmpty()) {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { scope.launch(Dispatchers.IO) { runCatching { CallStore.addEarlier(earlier, folder.id) } } }) {
                        Text(pluralStringResource(R.plurals.category_add_earlier, earlier.size, earlier.size))
                    }
                }
            }
        },
        confirmButton = { DialogConfirm(stringResource(R.string.done), onClick = onDismiss) },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContactRow(contact: FolderContact, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val numbers = contact.numbers.joinToString(", ") { isolate(it) }
            Text(contact.name?.let { isolate(it) } ?: numbers, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (contact.name != null) Text(numbers, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onRemove) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.rules_remove))
        }
    }
}

private fun nameOf(contact: FolderContact): String = isolate(contact.name ?: contact.numbers.first())

@Composable
private fun RuleRow(rule: CategoryRule, onEdit: () -> Unit, onRemove: () -> Unit) {
    val parts = listOfNotNull(
        rule.words.takeIf { it.isNotEmpty() }?.joinToString(", ") { isolate(it) },
        rule.people.takeIf { it.isNotEmpty() }?.joinToString(", ") { nameOf(it) },
        when (rule.direction) {
            Direction.INCOMING -> stringResource(R.string.filter_incoming)
            Direction.OUTGOING -> stringResource(R.string.filter_outgoing)
            else -> null
        },
        lengthLabel(rule.minMs, rule.maxMs),
        rule.apps.takeIf { it.isNotEmpty() }?.map { placeName(it) }?.joinToString(", "),
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable(onClick = onEdit).heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
            Text(parts.first(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (parts.size > 1) Text(parts.drop(1).joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onRemove) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.rules_remove))
        }
    }
}

@Composable
private fun CategoryRuleDialog(old: CategoryRule?, calls: List<CallRecord>, onSave: (CategoryRule) -> Unit, onDismiss: () -> Unit) {
    var words by rememberSaveable { mutableStateOf(old?.words.orEmpty().joinToString(", ")) }
    var rest by rememberSaveable(stateSaver = RuleSaver) { mutableStateOf((old ?: CategoryRule()).copy(words = emptyList())) }
    val rule = remember(words, rest) { rest.copy(words = SaidWords.parse(words)) }
    val pick = rememberContactPicker { rest = rest.withPeople(FolderRules.joined(rest.people, it, CallStore::sameNumber)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        title = { Text(stringResource(if (old == null) R.string.category_rule_new else R.string.category_rule_edit)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.category_rule_text))
                OutlinedTextField(
                    value = words,
                    onValueChange = { words = it.take(300) },
                    label = { Text(stringResource(R.string.category_rule_words)) },
                    supportingText = { Text(stringResource(R.string.category_rule_words_hint)) },
                    maxLines = 3,
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                    modifier = Modifier.fillMaxWidth(),
                )
                RulePart(stringResource(R.string.filter_contact)) {
                    if (rest.people.isNotEmpty()) {
                        Column { rest.people.forEach { contact -> ContactRow(contact) { rest = rest.withPeople(rest.people - contact) } } }
                    }
                    ActionButton(stringResource(R.string.rec_add_contact), onClick = pick, icon = Icons.Rounded.PersonAdd)
                    AnimatedVisibility(rest.people.size > 1 || rule.onlyPeople) {
                        Text(stringResource(if (rule.onlyPeople) R.string.category_rule_only_contacts else R.string.category_rule_contacts), style = MaterialTheme.typography.bodySmall)
                    }
                }
                RulePart(stringResource(R.string.category_rule_apps)) {
                    PlaceChips(calls, rest.apps) { app, on -> rest = rest.withApp(app, on) }
                }
                RulePart(stringResource(R.string.filter_direction)) {
                    ConnectedChoice(
                        listOf(null, Direction.INCOMING, Direction.OUTGOING), rest.direction,
                        label = {
                            stringResource(
                                when (it) {
                                    Direction.INCOMING -> R.string.filter_incoming
                                    Direction.OUTGOING -> R.string.filter_outgoing
                                    else -> R.string.filter_any
                                },
                            )
                        },
                        weight = { if (it == null) 0.7f else 1.15f },
                    ) { rest = rest.copy(direction = it) }
                }
                RulePart(stringResource(R.string.filter_length)) {
                    LengthSlider(rest.minMs, rest.maxMs) { min, max -> rest = rest.copy(minMs = min, maxMs = max) }
                }
            }
        },
        confirmButton = { DialogConfirm(stringResource(R.string.save), onClick = { onSave(rule) }, enabled = !rule.empty) },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
private fun placeName(app: String): String {
    val context = LocalContext.current
    return if (app == CategoryRule.PHONE) stringResource(R.string.category_rule_phone) else isolate(CallApps.name(context, app))
}

@Composable
private fun PlaceChips(calls: List<CallRecord>, chosen: List<String>, onChange: (String, Boolean) -> Unit) {
    val choices = rememberCallApps()
    val opened = remember { chosen }
    val apps = remember(choices, calls) {
        val here = choices?.all.orEmpty().map { it.packageName }
        val seen = calls.mapNotNull { it.appPackage?.takeIf(String::isNotBlank) }
        listOf(CategoryRule.PHONE) + (here + (seen + opened - CategoryRule.PHONE).sorted()).distinct()
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        apps.forEach { app ->
            val on = app in chosen
            FilterChip(
                selected = on,
                onClick = { onChange(app, !on) },
                label = { Text(placeName(app), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    when {
                        on -> Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                        app == CategoryRule.PHONE -> Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                        else -> CallAppIcon(app, FilterChipDefaults.IconSize)
                    }
                },
            )
        }
    }
}

private val RuleSaver = Saver<CategoryRule, String>(
    save = { CallStore.json.encodeToString(CategoryRule.serializer(), it) },
    restore = { CallStore.json.decodeFromString(CategoryRule.serializer(), it) },
)

@Composable
private fun RulePart(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

private const val PICK_LIMIT = 100

@Composable
private fun rememberContactPicker(onPick: (List<FolderContact>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPick)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        scope.launch { withContext(Dispatchers.IO) { pickedContacts(context, uri) }.takeIf { it.isNotEmpty() }?.let { picked(it) } }
    }
    return {
        val opened = Build.VERSION.SDK_INT >= 37 && runCatching {
            launcher.launch(
                Intent(ContactsPickerSessionContract.ACTION_PICK_CONTACTS)
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    .putExtra(ContactsPickerSessionContract.EXTRA_PICK_CONTACTS_SELECTION_LIMIT, PICK_LIMIT)
                    .putStringArrayListExtra(ContactsPickerSessionContract.EXTRA_PICK_CONTACTS_REQUESTED_DATA_FIELDS, arrayListOf(Phone.CONTENT_ITEM_TYPE)),
            )
        }.isSuccess
        if (!opened) runCatching { launcher.launch(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI)) }
    }
}

private fun pickedContacts(context: Context, uri: Uri): List<FolderContact> = runCatching {
    context.contentResolver.query(uri, arrayOf(Phone.NUMBER, Phone.DISPLAY_NAME, Phone.LOOKUP_KEY), null, null, null)?.use { c ->
        val rows = buildList {
            while (c.moveToNext()) {
                val number = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                add(Triple(c.getString(2) ?: number, c.getString(1)?.takeIf { it.isNotBlank() }, number))
            }
        }
        rows.groupBy { it.first }.map { (key, own) ->
            FolderContact(own.firstNotNullOfOrNull { it.second }, distinctNumbers(own.map { it.third } + numbersOf(context, key)))
        }
    }
}.getOrNull().orEmpty()

private fun distinctNumbers(numbers: List<String>): List<String> =
    numbers.fold(emptyList()) { kept, n -> if (kept.any { CallStore.sameNumber(it, n) }) kept else kept + n }

private fun numbersOf(context: Context, lookupKey: String): List<String> {
    if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
    return runCatching {
        context.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.NUMBER), "${Phone.LOOKUP_KEY} = ?", arrayOf(lookupKey), null)?.use { c ->
            buildList { while (c.moveToNext()) c.getString(0)?.takeIf { it.isNotBlank() }?.let(::add) }
        }
    }.getOrNull().orEmpty()
}
