package app.shizutalk.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.shizutalk.data.Direction

fun directionIcon(direction: Direction): ImageVector? = when (direction) {
    Direction.INCOMING -> Symbols.CallReceived
    Direction.OUTGOING -> Symbols.CallMade
    Direction.UNKNOWN -> null
}

@Composable
@ReadOnlyComposable
fun directionColor(direction: Direction): Color = when (direction) {
    Direction.INCOMING -> LocalCallColors.current.incoming
    Direction.OUTGOING -> LocalCallColors.current.outgoing
    Direction.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun DirectionArrow(direction: Direction, modifier: Modifier = Modifier) {
    val icon = directionIcon(direction) ?: return
    Icon(icon, contentDescription = null, tint = directionColor(direction), modifier = modifier)
}
