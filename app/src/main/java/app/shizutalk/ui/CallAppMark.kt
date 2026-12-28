package app.shizutalk.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.shizutalk.calls.CallApps
import app.shizutalk.data.CallRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberAppIcon(packageName: String, size: Dp): ImageBitmap? {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val cached = remember(packageName, px) { CallApps.cachedIcon(packageName, px) }
    val icon by produceState(cached?.bitmap?.asImageBitmap(), packageName, px) {
        value = if (cached != null) cached.bitmap?.asImageBitmap() else withContext(Dispatchers.IO) { CallApps.icon(context, packageName, px).bitmap?.asImageBitmap() }
    }
    return icon
}

@Composable
fun CallAppIcon(packageName: String, size: Dp, modifier: Modifier = Modifier, gap: Dp = 0.dp) {
    val icon = rememberAppIcon(packageName, size) ?: return
    Image(icon, contentDescription = null, modifier = modifier.size(size))
    if (gap > 0.dp) Spacer(Modifier.width(gap))
}

@Composable
fun CallAppLabel(call: CallRecord, modifier: Modifier = Modifier) {
    val packageName = call.appPackage ?: return
    val name = call.appName ?: return
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CallAppIcon(packageName, 18.dp, gap = 6.dp)
        Text(isolate(name), style = MaterialTheme.typography.labelLarge, color = colors.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
