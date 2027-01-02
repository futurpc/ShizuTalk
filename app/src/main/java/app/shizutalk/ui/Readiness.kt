package app.shizutalk.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import app.shizutalk.access.Access
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.AccessWay
import app.shizutalk.data.Settings
import app.shizutalk.shizuku.ShizukuLink
import app.shizutalk.wireless.AdbSwitches
import app.shizutalk.transcription.Speech
import app.shizutalk.transcription.SpeechPack

data class Readiness(
    val disclaimer: Boolean,
    val way: AccessWay,
    val wayPicked: Boolean,
    val access: AccessStatus,
    val accessAs: String?,
    val developerOptions: Boolean,
    val shizukuLegacyDenied: Boolean,
    val phone: Boolean,
    val contacts: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
    val pack: SpeechPack,
    val packInstalled: Boolean,
    val anyPack: Boolean,
    val supportedPixel: Boolean,
) {
    val canRecord: Boolean get() = disclaimer && access == AccessStatus.READY && phone && notifications
    val stepsDone: Int get() = listOf(disclaimer, access == AccessStatus.READY, phone, notifications, battery, packInstalled).count { it }
    val steps: Int get() = 6
}

fun readiness(context: Context): Readiness {
    fun granted(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    val pm = context.getSystemService(PowerManager::class.java)
    val pack = Speech.pack(context)
    return Readiness(
        disclaimer = Settings.get(context).disclaimerAccepted,
        way = Access.way(context),
        wayPicked = Access.picked(context) != null,
        access = Access.status(context),
        accessAs = Access.runningAs(context),
        developerOptions = AdbSwitches(context).developerOptions,
        shizukuLegacyDenied = !granted(ShizukuLink.LEGACY_PERMISSION),
        phone = granted(Manifest.permission.READ_PHONE_STATE) && granted(Manifest.permission.READ_CALL_LOG),
        contacts = granted(Manifest.permission.READ_CONTACTS),
        notifications = granted(Manifest.permission.POST_NOTIFICATIONS),
        battery = pm.isIgnoringBatteryOptimizations(context.packageName),
        pack = pack,
        packInstalled = Speech.isInstalled(context, pack),
        anyPack = Speech.anyInstalled(context),
        supportedPixel = isSupportedPixel(),
    )
}

fun isSupportedPixel(manufacturer: String = Build.MANUFACTURER, model: String = Build.MODEL): Boolean {
    if (!manufacturer.equals("Google", ignoreCase = true)) return false
    val n = Regex("""Pixel (\d+)""").find(model)?.groupValues?.get(1)?.toIntOrNull() ?: return false
    return n >= 8
}
