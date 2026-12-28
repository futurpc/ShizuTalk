package app.shizutalk.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.IntOffset
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.LocalNavAnimatedContentScope

@Composable
fun pageSettled(): () -> Boolean {
    val transition = LocalNavAnimatedContentScope.current.transition
    return { transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible }
}

object PageMotion {
    private val slide = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessLow, IntOffset.VisibilityThreshold)

    fun isBack(from: List<Any>, to: List<Any>): Boolean = to.size < from.size

    fun between(initial: Scene<*>, target: Scene<*>, rtl: Boolean): ContentTransform = when {
        isTabSwitch(initial, target) -> fadeThrough()
        isBack(stack(initial), stack(target)) -> back(rtl)
        else -> forward(rtl)
    }

    fun swipeBack(initial: Scene<*>, target: Scene<*>, rtl: Boolean): ContentTransform =
        if (isTabSwitch(initial, target)) fadeThrough() else swipeBack(rtl)

    const val TAB = "shizutalk.tab"

    val tab: Map<String, Any> = mapOf(TAB to true)

    fun isTabSwitch(initial: Scene<*>, target: Scene<*>): Boolean {
        val from = initial.entries.lastOrNull() ?: return false
        val to = target.entries.lastOrNull() ?: return false
        return from.metadata[TAB] == true && to.metadata[TAB] == true && from.contentKey != to.contentKey
    }

    fun fadeThrough(): ContentTransform =
        (fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) + scaleIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing), initialScale = 0.92f)) togetherWith
            fadeOut(tween(90, easing = FastOutLinearInEasing))

    fun forward(rtl: Boolean): ContentTransform {
        val side = if (rtl) -1 else 1
        return slideInHorizontally(slide) { it * side } togetherWith slideOutHorizontally(slide) { -it * side }
    }

    private val follow = tween<IntOffset>(400, easing = LinearEasing)

    fun back(rtl: Boolean): ContentTransform = slideBack(slide, rtl)

    fun swipeBack(rtl: Boolean): ContentTransform = slideBack(follow, rtl)

    private fun slideBack(spec: FiniteAnimationSpec<IntOffset>, rtl: Boolean): ContentTransform {
        val side = if (rtl) -1 else 1
        return slideInHorizontally(spec) { -it * side } togetherWith slideOutHorizontally(spec) { it * side }
    }

    private fun stack(scene: Scene<*>): List<Any> = (scene.previousEntries + scene.entries).map { it.contentKey }
}
