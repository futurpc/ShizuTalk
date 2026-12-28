package app.shizutalk.ui

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.shizutalk.R
import app.shizutalk.access.Access
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.AccessText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object AudioCheck {
    sealed interface Result {
        data object Split : Result

        data object Mixed : Result

        data object Denied : Result

        data class Failed(val access: AccessStatus, val reason: String) : Result
    }

    suspend fun run(context: Context): Result = withContext(Dispatchers.IO) {
        try {
            val probe = Access.capture(context).probe()
            fun ok(key: String) = probe.getString(key)?.startsWith("ok") == true
            when {
                ok("uplink") && ok("downlink") -> Result.Split
                ok("voiceCall") -> Result.Mixed
                else -> Result.Denied
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.Failed(Access.status(context), t.message ?: t.javaClass.simpleName)
        }
    }
}

private class CheckLook(val container: Color, val content: Color, val muted: Color, val badge: Color, val onBadge: Color, val icon: ImageVector)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AudioCheckCard(access: AccessStatus, modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.large, idleColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember(access) { mutableStateOf(false) }
    var result by remember(access) { mutableStateOf<AudioCheck.Result?>(null) }
    val colors = MaterialTheme.colorScheme
    val shown = if (running) null else result
    val look = when (shown) {
        null -> CheckLook(idleColor, colors.onSurface, colors.onSurfaceVariant, colors.secondaryContainer, colors.onSecondaryContainer, Icons.Rounded.GraphicEq)
        AudioCheck.Result.Split -> CheckLook(colors.primaryContainer, colors.onPrimaryContainer, colors.onPrimaryContainer, colors.primary, colors.onPrimary, Icons.Rounded.Check)
        AudioCheck.Result.Mixed -> CheckLook(colors.secondaryContainer, colors.onSecondaryContainer, colors.onSecondaryContainer, colors.secondary, colors.onSecondary, Icons.Rounded.Check)
        else -> CheckLook(colors.errorContainer, colors.onErrorContainer, colors.onErrorContainer, colors.error, colors.onError, Icons.Rounded.PriorityHigh)
    }
    val motion = MaterialTheme.motionScheme
    val container by animateColorAsState(look.container, motion.defaultEffectsSpec(), label = "check")
    val content by animateColorAsState(look.content, motion.defaultEffectsSpec(), label = "checkContent")
    val muted by animateColorAsState(look.muted, motion.defaultEffectsSpec(), label = "checkMuted")
    val badge by animateColorAsState(look.badge, motion.defaultEffectsSpec(), label = "checkBadge")
    val onBadge by animateColorAsState(look.onBadge, motion.defaultEffectsSpec(), label = "checkOnBadge")
    val ready = shown == AudioCheck.Result.Split || shown == AudioCheck.Result.Mixed
    val headline = when {
        running -> stringResource(R.string.check_running)
        shown == null -> stringResource(R.string.check_title)
        ready -> stringResource(R.string.check_ready)
        else -> stringResource(R.string.check_not_ready)
    }
    val detail = when (shown) {
        null -> stringResource(R.string.check_text)
        AudioCheck.Result.Split -> stringResource(R.string.check_split_detail)
        AudioCheck.Result.Mixed -> stringResource(R.string.check_mixed_detail)
        AudioCheck.Result.Denied -> stringResource(AccessText.denied(Access.way(context)))
        is AudioCheck.Result.Failed -> when (shown.access) {
            AccessStatus.NO_PERMISSION -> stringResource(R.string.step_shizuku_allow)
            AccessStatus.READY -> stringResource(R.string.check_failed, shown.reason)
            else -> stringResource(AccessText.problem(Access.way(context), shown.access))
        }
    }
    val start = {
        running = true
        scope.launch {
            result = AudioCheck.run(context)
            running = false
        }
    }
    Row(
        modifier.fillMaxWidth().clip(shape).background(container).animateContentSize(motion.defaultSpatialSpec()).padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(40.dp).background(badge, CircleShape), contentAlignment = Alignment.Center) {
            Crossfade(look.icon, animationSpec = motion.defaultEffectsSpec(), label = "checkIcon") { icon ->
                Icon(icon, contentDescription = null, tint = onBadge, modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 72.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(headline, style = MaterialTheme.typography.titleMedium, color = content, modifier = Modifier.heightIn(min = 40.dp).wrapContentHeight(Alignment.CenterVertically))
                if (running) {
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = colors.primary)
                } else {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = muted)
                }
            }
            val label = stringResource(if (shown == null) R.string.check_button else R.string.check_again)
            if (shown != null && !ready) {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { start() },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                ) { Text(label) }
            } else {
                FilledTonalButton(shapes = ButtonDefaults.shapes(), enabled = !running, onClick = { start() }) { Text(label) }
            }
        }
    }
}
