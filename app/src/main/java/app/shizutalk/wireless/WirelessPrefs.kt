package app.shizutalk.wireless

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

@SuppressLint("ApplySharedPref")
class WirelessPrefs internal constructor(private val prefs: SharedPreferences) {
    companion object {
        private const val KEPT_NETWORKS = 20

        fun get(context: Context) = WirelessPrefs(context.applicationContext.getSharedPreferences("wireless", Context.MODE_PRIVATE))
    }

    var paired: Boolean
        get() = prefs.getBoolean("paired", false)
        set(v) = prefs.edit { putBoolean("paired", v) }

    var startByItself: Boolean
        get() = prefs.getBoolean("startByItself", true)
        set(v) = prefs.edit { putBoolean("startByItself", v) }

    var tokens: List<String>
        get() = prefs.getString("tokens", null)?.split(' ').orEmpty().filter { it.isNotEmpty() }
        set(v) = prefs.edit(commit = true) { putString("tokens", v.joinToString(" ")) }

    val networks: List<String>
        get() = prefs.getString("networks", null)?.split(' ').orEmpty().filter { it.isNotEmpty() }

    fun rememberNetwork(network: String) =
        prefs.edit { putString("networks", (listOf(network) + networks).distinct().take(KEPT_NETWORKS).joinToString(" ")) }

    var lastLoss: Long
        get() = prefs.getLong("lastLoss", 0L)
        set(v) = prefs.edit { putLong("lastLoss", v) }

    var turnedUsbOn: Boolean
        get() = prefs.getBoolean("turnedUsbOn", false)
        set(v) = prefs.edit { putBoolean("turnedUsbOn", v) }

    var turnedWirelessOn: Boolean
        get() = prefs.getBoolean("turnedWirelessOn", false)
        set(v) = prefs.edit(commit = true) { putBoolean("turnedWirelessOn", v) }

    var pairingExpiryBefore: String?
        get() = prefs.getString("pairingExpiryBefore", null)
        set(v) = prefs.edit { putString("pairingExpiryBefore", v) }
}
