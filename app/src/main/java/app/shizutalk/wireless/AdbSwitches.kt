package app.shizutalk.wireless

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings.Global

class AdbSwitches(private val context: Context) {
    private companion object {
        const val WIRELESS = "adb_wifi_enabled"
        const val PAIRING_EXPIRY = "adb_allowed_connection_time"
        const val NEVER = "0"
        const val UNSET = "unset"
    }

    private val resolver = context.contentResolver
    private val prefs = WirelessPrefs.get(context)

    val writable: Boolean
        get() = context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    val developerOptions: Boolean get() = read(Global.DEVELOPMENT_SETTINGS_ENABLED) == "1"
    val usb: Boolean get() = read(Global.ADB_ENABLED) == "1"

    var wireless: Boolean
        get() = read(WIRELESS) == "1"
        set(v) { write(WIRELESS, if (v) "1" else "0") }

    fun borrowWireless() {
        prefs.turnedWirelessOn = true
        wireless = true
    }

    fun returnWireless() {
        if (!prefs.turnedWirelessOn) return
        if (writable) wireless = false
        prefs.turnedWirelessOn = false
    }

    fun keepUsbOn(): Boolean {
        if (!writable || usb) return false
        val turnedOn = write(Global.ADB_ENABLED, "1")
        if (turnedOn) prefs.turnedUsbOn = true
        return turnedOn
    }

    fun keepPairing() {
        if (!writable) return
        val now = read(PAIRING_EXPIRY)
        if (now == NEVER) return
        if (write(PAIRING_EXPIRY, NEVER)) prefs.pairingExpiryBefore = now ?: UNSET
    }

    fun releasePairing() {
        val before = prefs.pairingExpiryBefore ?: return
        if (writable && read(PAIRING_EXPIRY) == NEVER) write(PAIRING_EXPIRY, before.takeIf { it != UNSET })
        prefs.pairingExpiryBefore = null
    }

    fun giveBack() {
        releasePairing()
        returnWireless()
        if (prefs.turnedUsbOn && writable) write(Global.ADB_ENABLED, "0")
        prefs.turnedUsbOn = false
    }

    private fun read(name: String): String? = runCatching { Global.getString(resolver, name) }.getOrNull()

    private fun write(name: String, value: String?): Boolean = runCatching { Global.putString(resolver, name, value) }.getOrDefault(false)
}
