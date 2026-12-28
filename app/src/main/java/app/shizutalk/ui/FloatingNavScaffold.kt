package app.shizutalk.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val FloatingNavClearance: Dp = 88.dp

@Composable
fun floatingNavPadding(): Dp = FloatingNavClearance + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxScope.FloatingNavOverlay(
    items: List<FloatingNavItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    visible: Boolean = true,
    vibrant: Boolean = false,
    fab: (@Composable () -> Unit)? = null,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible && !WindowInsets.isImeVisible,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 12.dp),
        enter = fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 },
        exit = fadeOut(motion.fastEffectsSpec()) + slideOutVertically(motion.fastSpatialSpec()) { it / 2 },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FloatingNavBar(items, selectedKey, onSelect, vibrant = vibrant)

            var lastFab by remember { mutableStateOf(fab) }
            if (fab != null) lastFab = fab

            AnimatedVisibility(
                visible = fab != null,
                enter = expandHorizontally(motion.defaultSpatialSpec(), expandFrom = Alignment.Start) +
                    fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.6f),
                exit = shrinkHorizontally(motion.fastSpatialSpec(), shrinkTowards = Alignment.Start) +
                    fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.6f),
            ) {
                Row(Modifier.pointerInput(Unit) {}) { Spacer(Modifier.width(12.dp)); lastFab?.invoke() }
            }
        }
    }
}
