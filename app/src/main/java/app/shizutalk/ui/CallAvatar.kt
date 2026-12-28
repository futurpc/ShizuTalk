@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.shizutalk.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.shizutalk.calls.ContactPhotos
import app.shizutalk.data.CallRecord

val AvatarSize = 44.dp

@Composable
fun CallAvatar(call: CallRecord, tint: Color, modifier: Modifier = Modifier, iconSize: Dp = 20.dp) {
    val photo = rememberContactPhoto(call)
    val letter = remember(call.name) { call.name?.trim()?.firstOrNull()?.uppercaseChar()?.toString() }
    Crossfade(photo, modifier.fillMaxSize(), animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(), label = "avatarPhoto") { image ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                image != null -> Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
                letter != null -> Text(letter, style = MaterialTheme.typography.titleMedium, color = tint)
                else -> Icon(Icons.Rounded.Call, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
            }
        }
    }
}

@Composable
private fun rememberContactPhoto(call: CallRecord): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val sizePx = with(LocalDensity.current) { AvatarSize.roundToPx() }
    val fileImport = call.imported && call.importKey != null
    val key = remember(call.number, fileImport) { if (fileImport) null else ContactPhotos.key(call.number) }
    val version by ContactPhotos.version.collectAsState()
    val photo = remember(key) { mutableStateOf(ContactPhotos.peek(key)) }
    LaunchedEffect(key, version) { photo.value = key?.let { ContactPhotos.load(context, it, sizePx) } }
    return photo.value
}
