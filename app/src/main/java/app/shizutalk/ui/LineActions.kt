@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.shizutalk.R
import app.shizutalk.data.Segment
import app.shizutalk.data.Speaker

class LineMenu(val onEdit: (() -> Unit)?, val onCopy: () -> Unit, val onShare: () -> Unit, val onDelete: (() -> Unit)?)

internal class AboveLine(private val gap: Int, private val top: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = anchorBounds.center.x - popupContentSize.width / 2
        val above = anchorBounds.top - popupContentSize.height - gap
        val below = anchorBounds.bottom + gap
        val y = when {
            above >= top -> above
            below >= top && below + popupContentSize.height <= windowSize.height -> below
            else -> top
        }
        return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), y)
    }
}

@Composable
fun LineActionsAbove(menu: LineMenu?) {
    val shown = remember { MutableTransitionState(false) }
    val last = remember { arrayOfNulls<LineMenu>(1) }
    if (menu != null) last[0] = menu
    shown.targetState = menu != null
    if (!shown.currentState && !shown.targetState) return
    val actions = last[0] ?: return
    val motion = MaterialTheme.motionScheme
    val density = LocalDensity.current
    val statusBar = WindowInsets.statusBars.getTop(density)
    val position = remember(density, statusBar) { AboveLine(gap = 0, top = statusBar + with(density) { TopAppBarDefaults.TopAppBarExpandedHeight.roundToPx() }) }
    Popup(
        popupPositionProvider = position,
        properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        AnimatedVisibility(
            shown,
            enter = fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.9f),
            exit = fadeOut(motion.fastEffectsSpec()),
        ) {
            Box(Modifier.padding(12.dp)) { LineToolbar(actions) }
        }
    }
}

@Composable
fun LineActionsDocked(menu: LineMenu?, modifier: Modifier = Modifier) {
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = menu,
        contentKey = { it != null },
        modifier = modifier,
        contentAlignment = Alignment.BottomCenter,
        transitionSpec = {
            (fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 } + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.9f))
                .togetherWith(fadeOut(motion.fastEffectsSpec()) + slideOutVertically(motion.fastSpatialSpec()) { it / 2 })
                .using(SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() })
        },
        label = "lineToolbar",
    ) { actions -> if (actions != null) LineToolbar(actions) }
}

@Composable
private fun LineToolbar(actions: LineMenu) {
    val shape = FloatingToolbarDefaults.ContainerShape
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = Modifier.floatingLift(shape, MaterialTheme.colorScheme.primary),
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        shape = shape,
    ) {
        actions.onEdit?.let { SelectionAction(Icons.Rounded.Edit, stringResource(R.string.transcript_edit), onClick = it) }
        SelectionAction(Icons.Rounded.ContentCopy, stringResource(R.string.line_copy), onClick = actions.onCopy)
        SelectionAction(Icons.Rounded.Share, stringResource(R.string.share), onClick = actions.onShare)
        actions.onDelete?.let { SelectionAction(Symbols.Delete, stringResource(R.string.delete), danger = true, onClick = it) }
    }
}

@Composable
fun LineSelectionBar(count: Int, onClear: () -> Unit, onAll: () -> Unit) {
    TopAppBar(
        navigationIcon = {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClear) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.selection_clear)) }
        },
        title = { Text(pluralStringResource(R.plurals.selected_count, count, count)) },
        actions = {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onAll) { Icon(Icons.Rounded.SelectAll, contentDescription = stringResource(R.string.select_all)) }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    )
}

fun linesText(segments: List<Segment>, name: (Speaker) -> String?): String =
    segments.singleOrNull()?.text ?: segments.joinToString("\n") { s -> name(s.speaker)?.let { "$it: ${s.text}" } ?: s.text }
