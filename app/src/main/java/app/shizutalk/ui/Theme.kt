package app.shizutalk.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import app.shizutalk.data.Settings
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF00687A), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB0EBFF), onPrimaryContainer = Color(0xFF001F26),
    secondary = Color(0xFF4B6269), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCEE7EF), onSecondaryContainer = Color(0xFF061F25),
    tertiary = Color(0xFFA33B1E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDBD1), onTertiaryContainer = Color(0xFF3B0900),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5FAFC), onBackground = Color(0xFF171C1E),
    surface = Color(0xFFF5FAFC), onSurface = Color(0xFF171C1E),
    surfaceVariant = Color(0xFFDBE4E7), onSurfaceVariant = Color(0xFF3F484B),
    outline = Color(0xFF6F797B), outlineVariant = Color(0xFFBFC8CB),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFEFF4F6),
    surfaceContainer = Color(0xFFE9EFF1), surfaceContainerHigh = Color(0xFFE3E9EB),
    surfaceContainerHighest = Color(0xFFDEE3E5),
    inverseSurface = Color(0xFF2B3133), inverseOnSurface = Color(0xFFECF2F4), inversePrimary = Color(0xFF84D2E6),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF84D2E6), onPrimary = Color(0xFF003640),
    primaryContainer = Color(0xFF004E5C), onPrimaryContainer = Color(0xFFB0EBFF),
    secondary = Color(0xFFB2CBD3), onSecondary = Color(0xFF1D343A),
    secondaryContainer = Color(0xFF344A51), onSecondaryContainer = Color(0xFFCEE7EF),
    tertiary = Color(0xFFFFB5A0), onTertiary = Color(0xFF5F1600),
    tertiaryContainer = Color(0xFF842509), onTertiaryContainer = Color(0xFFFFDBD1),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1416), onBackground = Color(0xFFDEE3E5),
    surface = Color(0xFF0F1416), onSurface = Color(0xFFDEE3E5),
    surfaceVariant = Color(0xFF3F484B), onSurfaceVariant = Color(0xFFBFC8CB),
    outline = Color(0xFF899295), outlineVariant = Color(0xFF3F484B),
    surfaceContainerLowest = Color(0xFF0A0F11), surfaceContainerLow = Color(0xFF171C1E),
    surfaceContainer = Color(0xFF1B2022), surfaceContainerHigh = Color(0xFF252B2D),
    surfaceContainerHighest = Color(0xFF303638),
    inverseSurface = Color(0xFFDEE3E5), inverseOnSurface = Color(0xFF2B3133), inversePrimary = Color(0xFF00687A),
)

object BrandColors {
    val light = Light
    val dark = Dark
    val lightCalls get() = LightCalls
    val darkCalls get() = DarkCalls
}

@Immutable
class CallColors(val incoming: Color, val outgoing: Color)

private val LightCalls = CallColors(incoming = Color(0xFF0061A4), outgoing = Color(0xFF006E1C))
private val DarkCalls = CallColors(incoming = Color(0xFF9FCAFF), outgoing = Color(0xFF78DC77))

val LocalCallColors = staticCompositionLocalOf { LightCalls }

private val base = Typography()
private val ShizuTalkType = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

private val ShizuTalkShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShizuTalkTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val settings = Settings.get(context)
    settings.version.collectAsState().value
    val dark = isSystemInDarkTheme()
    val scheme = when {
        settings.dynamicColor -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = ShizuTalkType,
        shapes = ShizuTalkShapes,
    ) {
        CompositionLocalProvider(LocalCallColors provides if (dark) DarkCalls else LightCalls, content = content)
    }
}
