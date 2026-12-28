@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Modifier.listMotion(item: LazyItemScope): Modifier {
    val motion = MaterialTheme.motionScheme
    return with(item) {
        this@listMotion.animateItem(
            fadeInSpec = motion.defaultEffectsSpec(),
            placementSpec = motion.defaultSpatialSpec(),
            fadeOutSpec = motion.fastEffectsSpec(),
        )
    }
}

@Composable
fun animatedDp(target: Dp, instant: Boolean): Dp {
    val spec = if (instant) snap() else MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
    val value by animateDpAsState(target, spec, label = "listDp")
    return value
}

@Composable
fun animatedSegmentShape(segment: Segment, instant: Boolean): Shape {
    val outer = 24.dp
    val inner = 4.dp
    val top = animatedDp(if (segment == Segment.SINGLE || segment == Segment.FIRST) outer else inner, instant)
    val bottom = animatedDp(if (segment == Segment.SINGLE || segment == Segment.LAST) outer else inner, instant)
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun liftOnChange(trigger: Any?): Float {
    val last = remember { arrayOf(trigger) }
    var lifted by remember { mutableStateOf(false) }
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(trigger) {
        if (last[0] == trigger) return@LaunchedEffect
        last[0] = trigger
        lifted = true
        Animatable(0f).animateTo(1f, settle)
        lifted = false
    }
    return if (lifted) 1f else 0f
}
