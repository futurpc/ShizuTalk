package app.shizutalk.drive

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class DrivePrefs internal constructor(private val prefs: SharedPreferences) {
    companion object {
        @Volatile private var instance: DrivePrefs? = null
        fun get(context: Context): DrivePrefs = instance ?: synchronized(this) {
            instance ?: DrivePrefs(context.applicationContext.getSharedPreferences("drive", Context.MODE_PRIVATE)).also { instance = it }
        }
    }

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun changed() { _version.value++ }

    var connected: Boolean
        get() = prefs.getBoolean("connected", false)
        set(v) { prefs.edit().putBoolean("connected", v).apply(); changed() }

    var account: String?
        get() = prefs.getString("account", null)
        set(v) { prefs.edit().putString("account", v).apply(); changed() }

    var refsAccount: String?
        get() = prefs.getString("refsAccount", null)
        set(v) { prefs.edit().putString("refsAccount", v).apply() }

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(v) { prefs.edit().putBoolean("enabled", v).apply(); changed() }

    val everConnected: Boolean get() = prefs.getBoolean("everConnected", false) || prefs.contains("enabled")

    var wifiOnly: Boolean
        get() = prefs.getBoolean("wifiOnly", true)
        set(v) { prefs.edit().putBoolean("wifiOnly", v).apply(); changed() }

    var chargingOnly: Boolean
        get() = prefs.getBoolean("chargingOnly", false)
        set(v) { prefs.edit().putBoolean("chargingOnly", v).apply(); changed() }

    var pinnedOnly: Boolean
        get() = prefs.getBoolean("pinnedOnly", false)
        set(v) { prefs.edit().putBoolean("pinnedOnly", v).apply(); changed() }

    var keepOnPhone: Boolean
        get() = prefs.getBoolean("keepOnPhone", true)
        set(v) { prefs.edit().putBoolean("keepOnPhone", v).apply(); changed() }

    var folderId: String?
        get() = prefs.getString("folderId", null)
        set(v) { prefs.edit().putString("folderId", v).apply() }

    var lastBackup: Long
        get() = prefs.getLong("lastBackup", 0L)
        set(v) { prefs.edit().putLong("lastBackup", v).apply(); changed() }

    var lastError: String?
        get() = prefs.getString("lastError", null)
        set(v) { if (v != lastError) { prefs.edit().putString("lastError", v).apply(); changed() } }

    var needsReconnect: Boolean
        get() = prefs.getBoolean("needsReconnect", false)
        set(v) { if (v != needsReconnect) { prefs.edit().putBoolean("needsReconnect", v).apply(); changed() } }

    var full: Boolean
        get() = prefs.getBoolean("full", false)
        set(v) { if (v != full) { prefs.edit().putBoolean("full", v).apply(); changed() } }

    val active: Boolean get() = connected && enabled

    val options: SyncRules.Options get() = SyncRules.Options(pinnedOnly = pinnedOnly, keepOnPhone = keepOnPhone)

    fun markConnected(email: String?) {
        val edit = prefs.edit()
            .putString("account", email)
            .putBoolean("connected", true)
            .putBoolean("everConnected", true)
            .putBoolean("needsReconnect", false)
        if (!everConnected) edit.putBoolean("enabled", true)
        edit.apply()
        changed()
    }

    fun disconnect() {
        prefs.edit()
            .putBoolean("connected", false)
            .remove("account")
            .remove("folderId")
            .remove("lastError")
            .putBoolean("needsReconnect", false)
            .putBoolean("full", false)
            .apply()
        changed()
    }
}
