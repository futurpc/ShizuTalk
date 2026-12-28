package app.shizutalk.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

fun isolate(text: String): String = "\u2068$text\u2069"

fun isRtlContent(texts: Sequence<String>): Boolean = directionOf(texts) == LayoutDirection.Rtl

fun directionOf(texts: Sequence<String>): LayoutDirection? {
    var rtl = 0
    var ltr = 0
    texts.forEach { text ->
        text.forEach { c ->
            when (Character.getDirectionality(c)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtl++
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltr++
            }
        }
    }
    return when {
        rtl > ltr -> LayoutDirection.Rtl
        ltr > rtl -> LayoutDirection.Ltr
        else -> null
    }
}

@Composable
fun ContentDirection(rtl: Boolean, content: @Composable () -> Unit) {
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
}

@Composable
fun ContentDirection(text: String, content: @Composable () -> Unit) {
    val direction = remember(text) { directionOf(sequenceOf(text)) } ?: LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides direction, content = content)
}
