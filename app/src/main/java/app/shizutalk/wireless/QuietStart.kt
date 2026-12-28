package app.shizutalk.wireless

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import app.shizutalk.access.Access
import app.shizutalk.access.AccessWay
import app.shizutalk.work.ShizukuWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

object QuietStart {
    private const val REQUEST = 41
    private const val AGAIN_AFTER_MS = 10 * 60_000L

    internal fun possible(context: Context): Boolean {
        val prefs = WirelessPrefs.get(context)
        return Access.way(context) == AccessWay.BUILT_IN && prefs.paired && prefs.startByItself && AdbSwitches(context).writable
    }

    fun arm(context: Context) {
        if (!possible(context) || WirelessLink.runningAs() != null) return
        val wifi = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        runCatching { context.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(wifi, wifiArrived(context)) }
    }

    fun disarm(context: Context) {
        runCatching { context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifiArrived(context)) }
    }

    fun lost(context: Context) {
        val prefs = WirelessPrefs.get(context)
        val now = System.currentTimeMillis()
        if (!mayRepeat(prefs.lastLoss, now)) return
        prefs.lastLoss = now
        arm(context)
    }

    internal fun mayRepeat(last: Long, now: Long): Boolean = now < last || now - last >= AGAIN_AFTER_MS

    private fun wifiArrived(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, WifiArrivedReceiver::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

class WifiArrivedReceiver : BroadcastReceiver() {
    private companion object {
        const val LIMIT_MS = 40_000L
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (!QuietStart.possible(app)) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeoutOrNull(LIMIT_MS) { WirelessStart.run(app, quiet = true) }
                ShizukuWatch.refresh(app)
            } finally {
                pending.finish()
            }
        }
    }
}
