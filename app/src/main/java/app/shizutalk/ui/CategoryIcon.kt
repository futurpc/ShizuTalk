package app.shizutalk.ui

import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.shizutalk.R
import app.shizutalk.data.CategoryMark
import app.shizutalk.data.Folder

object CategoryIcons {
    private val symbols: Map<String, ImageVector> = linkedMapOf(
        "work" to Icons.Rounded.Work, "home" to Icons.Rounded.Home, "favorite" to Icons.Rounded.Favorite, "group" to Icons.Rounded.Group,
        "child" to Icons.Rounded.ChildCare, "pets" to Icons.Rounded.Pets, "medical" to Icons.Rounded.MedicalServices, "school" to Icons.Rounded.School,
        "business" to Icons.Rounded.Apartment, "support" to Icons.Rounded.SupportAgent, "payments" to Icons.Rounded.Payments, "bank" to Icons.Rounded.AccountBalance,
        "legal" to Icons.Rounded.Gavel, "shopping" to Icons.Rounded.ShoppingCart, "delivery" to Icons.Rounded.LocalShipping, "repair" to Icons.Rounded.Build,
        "car" to Icons.Rounded.DirectionsCar, "travel" to Icons.Rounded.Flight, "food" to Icons.Rounded.Restaurant, "fitness" to Icons.Rounded.FitnessCenter,
        "music" to Icons.Rounded.MusicNote, "event" to Icons.Rounded.Event, "idea" to Icons.Rounded.Lightbulb, "important" to Icons.Rounded.PriorityHigh,
    )

    private val colors: Map<String, Pair<Color, Color>> = linkedMapOf(
        "blue" to (Color(0xFF0061A4) to Color(0xFF9FCAFF)), "purple" to (Color(0xFF7B3FE4) to Color(0xFFD0BCFF)),
        "pink" to (Color(0xFFB8286F) to Color(0xFFFFB0CF)), "red" to (Color(0xFFC5221F) to Color(0xFFFF9E94)),
        "orange" to (Color(0xFFB85000) to Color(0xFFFFB077)), "yellow" to (Color(0xFF946800) to Color(0xFFF7C948)),
        "green" to (Color(0xFF006E1C) to Color(0xFF78DC77)), "brown" to (Color(0xFF7A5142) to Color(0xFFDDB8A6)),
        "gray" to (Color(0xFF5F6368) to Color(0xFFBDC1C6)),
    )

    val names: List<String> = symbols.keys.toList()
    val colorNames: List<String?> = listOf<String?>(null) + colors.keys

    fun symbol(name: String?): ImageVector? = symbols[name]

    @Composable
    fun color(name: String?): Color {
        val pair = colors[name] ?: return MaterialTheme.colorScheme.primary
        return if (isSystemInDarkTheme()) pair.second else pair.first
    }

    fun lastEmoji(text: String): String? {
        val parts = BreakIterator.getCharacterInstance().apply { setText(text) }
        var found: String? = null
        var from = parts.first()
        var to = parts.next()
        while (to != BreakIterator.DONE) {
            text.substring(from, to).let(::asEmoji)?.let { found = it }
            from = to
            to = parts.next()
        }
        return found
    }

    private fun asEmoji(part: String): String? {
        val points = part.codePoints().toArray()
        return when {
            points.any { UCharacter.hasBinaryProperty(it, UProperty.EMOJI_PRESENTATION) } || 0xFE0F in points || 0x20E3 in points -> part
            points.any { UCharacter.hasBinaryProperty(it, UProperty.EXTENDED_PICTOGRAPHIC) } -> part + "\uFE0F"
            else -> null
        }
    }
}

@Composable
fun CategoryIcon(icon: String?, size: Dp, fallbackTint: Color, fallback: ImageVector) {
    val mark = CategoryMark.of(icon)
    val symbol = CategoryIcons.symbol(mark.symbol)
    val emoji = mark.emoji
    when {
        symbol != null -> Icon(symbol, contentDescription = null, tint = CategoryIcons.color(mark.color), modifier = Modifier.size(size))
        emoji != null -> {
            val text = with(LocalDensity.current) { (size * 0.82f).toSp() }
            Box(Modifier.size(size).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                Text(emoji, style = TextStyle(fontSize = text, lineHeight = text, textAlign = TextAlign.Center), maxLines = 1, softWrap = false)
            }
        }
        else -> Icon(fallback, contentDescription = null, tint = fallbackTint, modifier = Modifier.size(size))
    }
}

@Composable
fun CategoryEditDialog(folder: Folder?, onSave: (String, String?) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(folder?.name.orEmpty()) }
    val before = remember { CategoryMark.of(folder?.icon) }
    var symbol by rememberSaveable { mutableStateOf(before.symbol) }
    var color by rememberSaveable { mutableStateOf(before.color) }
    var emoji by rememberSaveable { mutableStateOf(before.emoji) }
    fun pick(name: String?) { symbol = name; emoji = null }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (folder == null) focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        title = { Text(stringResource(if (folder == null) R.string.folder_new else R.string.folder_rename)) },
        text = {
            Column(Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text(stringResource(R.string.folder_name)) },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Choices(stringResource(R.string.category_icon)) {
                    Choice(stringResource(R.string.category_icon_none), symbol == null && emoji == null, { pick(null) }) {
                        Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                    }
                    val tint = CategoryIcons.color(color)
                    CategoryIcons.names.forEachIndexed { i, name ->
                        Choice(stringResource(R.string.category_icon_number, i + 1), symbol == name, { pick(name) }) {
                            Icon(CategoryIcons.symbol(name)!!, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                Choices(stringResource(R.string.category_color)) {
                    CategoryIcons.colorNames.forEachIndexed { i, name ->
                        Choice(stringResource(R.string.category_color_number, i + 1), color == name, { color = name }) {
                            Box(Modifier.size(24.dp).background(CategoryIcons.color(name), CircleShape))
                        }
                    }
                }
                OutlinedTextField(
                    value = emoji.orEmpty(),
                    onValueChange = { typed ->
                        val found = CategoryIcons.lastEmoji(typed)
                        if (found != null) {
                            emoji = found
                            symbol = null
                        } else if (typed.isEmpty()) {
                            emoji = null
                        }
                    },
                    label = { Text(stringResource(R.string.category_emoji)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { DialogConfirm(stringResource(R.string.save), onClick = { onSave(name, CategoryMark(symbol, color, emoji).text) }, enabled = name.isNotBlank()) },
        dismissButton = { DialogCancel(onClick = onDismiss) },
    )
}

@Composable
private fun Choices(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween, maxItemsInEachRow = 5) { content() }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onPick: () -> Unit, content: @Composable () -> Unit) {
    val ring = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .size(48.dp)
            .padding(2.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(2.dp, ring, CircleShape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onPick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}
