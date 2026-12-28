package app.shizutalk.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

data class FloatingNavItem(
    val key: String,
    val icon: ImageVector,
    val label: String,
)

private val ITEM_HEIGHT = 52.dp

fun Modifier.floatingLift(shape: Shape, glow: Color): Modifier =
    shadow(10.dp, shape, ambientColor = glow, spotColor = glow)

@Composable
fun FloatingNavBar(
    items: List<FloatingNavItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    vibrant: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (vibrant) scheme.primaryContainer else scheme.surfaceContainerHigh
    val idle = if (vibrant) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant
    val shape = RoundedCornerShape(32.dp)

    val motion = MaterialTheme.motionScheme
    var from by remember { mutableStateOf(selectedKey) }
    var to by remember { mutableStateOf(selectedKey) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(selectedKey) {
        if (selectedKey == to) return@LaunchedEffect
        from = to
        to = selectedKey
        progress.snapTo(0f)
        progress.animateTo(1f, motion.defaultSpatialSpec())
    }
    fun reveal(key: String): Float {
        val p = progress.value.coerceIn(0f, 1f)
        return when {
            from == to -> if (key == to) 1f else 0f
            key == to -> p
            key == from -> 1f - p
            else -> 0f
        }
    }

    Surface(
        modifier = modifier.floatingLift(shape, scheme.primary),
        shape = shape,
        color = container,
        border = BorderStroke(1.dp, scheme.onSurface.copy(alpha = 0.06f)),
    ) {
        Layout(
            modifier = Modifier
                .padding(6.dp)
                .selectableGroup(),
            content = {
                Box(Modifier.clip(RoundedCornerShape(26.dp)).background(scheme.primary))
                items.forEach { item ->
                    val selected = item.key == selectedKey
                    val fg = lerp(idle, scheme.onPrimary, reveal(item.key))
                    Row(
                        Modifier
                            .height(ITEM_HEIGHT)
                            .widthIn(min = ITEM_HEIGHT)
                            .clip(RoundedCornerShape(26.dp))
                            .selectable(selected = selected, interactionSource = null, indication = null, role = Role.Tab, onClick = { if (!selected) onSelect(item.key) })
                            .semantics { contentDescription = item.label }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(item.icon, contentDescription = null, tint = fg, modifier = Modifier.size(24.dp))
                        Text(
                            item.label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,

                            modifier = Modifier.revealWidth { reveal(item.key) }.padding(start = 8.dp).clearAndSetSemantics { },
                        )
                    }
                }
            },
        ) { measurables, _ ->
            val gap = 4.dp.roundToPx()
            val h = ITEM_HEIGHT.roundToPx()
            val placeables = measurables.drop(1).map { it.measure(Constraints(minHeight = h, maxHeight = h)) }
            var x = 0
            val lefts = placeables.map { pl -> x.also { x += pl.width + gap } }
            val width = (x - gap).coerceAtLeast(0)
            val iTo = items.indexOfFirst { it.key == to }.coerceAtLeast(0)
            val iFrom = items.indexOfFirst { it.key == from }.takeIf { it >= 0 } ?: iTo
            val p = progress.value
            val left = lerp(lefts[iFrom], lefts[iTo], p)
            val right = lerp(lefts[iFrom] + placeables[iFrom].width, lefts[iTo] + placeables[iTo].width, p)
            val highlight = measurables[0].measure(Constraints.fixed((right - left).coerceAtLeast(0), h))
            layout(width, h) {
                highlight.placeRelative(left, 0)
                placeables.forEachIndexed { i, pl -> pl.placeRelative(lefts[i], 0) }
            }
        }
    }
}

private fun Modifier.revealWidth(fraction: () -> Float): Modifier =
    graphicsLayer { alpha = fraction() }
        .clipToBounds()
        .layout { measurable, constraints ->
            val pl = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
            layout((pl.width * fraction()).roundToInt(), pl.height) { pl.placeRelative(0, 0) }
        }

@Composable
fun FloatingNavFab(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier.size(64.dp),
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(28.dp))
    }
}
