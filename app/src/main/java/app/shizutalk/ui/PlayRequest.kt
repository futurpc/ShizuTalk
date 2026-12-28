package app.shizutalk.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import java.util.UUID

object PlayRequest {
    private const val PREFS = "widget"
    private const val KEY = "playKey"
    val callId = mutableStateOf<String?>(null)

    @Synchronized
    fun key(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(KEY, it).commit() }
    }

    fun allowed(context: Context, key: String?): Boolean = key != null && key == key(context)

    fun take(id: String): Boolean {
        if (callId.value != id) return false
        callId.value = null
        return true
    }
}

@Composable
fun PlayWhenAsked(id: String, player: PlayerState) {
    val asked = PlayRequest.callId.value == id
    LaunchedEffect(id, asked, player.ready) {
        if (asked && player.ready && PlayRequest.take(id)) player.play()
    }
    DisposableEffect(id) {
        onDispose { PlayRequest.take(id) }
    }
}
