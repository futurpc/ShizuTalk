package app.shizutalk.calls

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Process
import app.shizutalk.access.Access
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object OverlayAccess {
    enum class State { ALLOWED, MISSING, RESTRICTED, RESTRICTED_SEEN }

    enum class Trip { NONE, OVERLAY, APP_INFO }

    private const val RESTRICTED_OP = "android:access_restricted_settings"

    @Volatile var lastTrip = Trip.NONE

    fun allowed(context: Context): Boolean = android.provider.Settings.canDrawOverlays(context)

    fun state(context: Context): State {
        if (allowed(context)) {
            lastTrip = Trip.NONE
            return State.ALLOWED
        }
        return restriction(Build.VERSION.SDK_INT, restrictedMode(context), installSource(context), lastTrip)
    }

    fun restriction(sdk: Int, mode: Int?, source: Int?, trip: Trip): State = when {
        sdk < Build.VERSION_CODES.VANILLA_ICE_CREAM -> State.MISSING
        mode == AppOpsManager.MODE_IGNORED -> State.RESTRICTED_SEEN
        mode == AppOpsManager.MODE_ERRORED -> State.RESTRICTED
        mode == AppOpsManager.MODE_ALLOWED -> State.MISSING
        source != PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE && source != PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE -> State.MISSING
        mode != null || trip == Trip.NONE -> State.RESTRICTED
        trip == Trip.OVERLAY -> State.RESTRICTED_SEEN
        else -> State.MISSING
    }

    private fun restrictedMode(context: Context): Int? = try {
        context.getSystemService(AppOpsManager::class.java)?.unsafeCheckOpNoThrow(RESTRICTED_OP, Process.myUid(), context.packageName)
    } catch (e: Exception) {
        null
    }

    private fun installSource(context: Context): Int? = try {
        context.packageManager.getInstallSourceInfo(context.packageName).packageSource
    } catch (e: Exception) {
        null
    }

    suspend fun grant(context: Context): Boolean {
        if (allowed(context)) return true
        if (!Access.ready(context)) return false
        val done = withTimeoutOrNull(9_000) {
            runCatching { withContext(Dispatchers.IO) { Access.capture(context).allowFloatingButton() } }.getOrNull()
        }
        if (done != true) return allowed(context)
        repeat(20) {
            if (allowed(context)) return true
            delay(50)
        }
        return allowed(context)
    }
}
