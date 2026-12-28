package app.shizutalk.wireless

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object WirelessStart {
    enum class Outcome { STARTED, NOT_PAIRED, NO_WIFI, SWITCHED_OFF, NEARBY_DENIED, NOT_FOUND, FAILED }

    private const val TAG = "WirelessStart"
    private const val FIND_MS = 15_000L
    private const val ALLOW_MS = 30_000L
    private const val HOLD_MS = 1_500L
    private const val STEP_MS = 250L

    private val lock = Mutex()
    private val _busy = MutableStateFlow(false)
    private val _last = MutableStateFlow<Outcome?>(null)
    val busy: StateFlow<Boolean> = _busy
    val last: StateFlow<Outcome?> = _last

    fun nearbyAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
        context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

    fun forget() {
        _last.value = null
    }

    suspend fun run(context: Context, quiet: Boolean = false): Outcome = lock.withLock {
        _busy.value = true
        try {
            withContext(Dispatchers.IO) { start(context.applicationContext, quiet) }.also {
                Log.i(TAG, "start: $it")
                _last.value = it.takeIf { outcome -> outcome != Outcome.STARTED }
            }
        } finally {
            _busy.value = false
        }
    }

    private suspend fun start(context: Context, quiet: Boolean): Outcome {
        val prefs = WirelessPrefs.get(context)
        val switches = AdbSwitches(context)
        if (WirelessLink.await(1_000)) return Outcome.STARTED
        if (!prefs.paired) return Outcome.NOT_PAIRED
        if (!nearbyAllowed(context)) return Outcome.NEARBY_DENIED
        val network = HomeNetwork.current(context) ?: return Outcome.NO_WIFI
        val borrowed = !switches.wireless
        if (borrowed) {
            if (!switches.writable) return Outcome.SWITCHED_OFF
            if (quiet && network !in prefs.networks) return Outcome.SWITCHED_OFF
        }
        if (switches.keepUsbOn()) delay(HOLD_MS)
        if (borrowed) switches.borrowWireless()
        try {
            if (borrowed && !staysOn(switches, if (quiet) HOLD_MS else ALLOW_MS)) return Outcome.SWITCHED_OFF
            val outcome = connect(context)
            if (outcome == Outcome.STARTED) {
                prefs.rememberNetwork(network)
                settle(context, switches)
            }
            return outcome
        } finally {
            if (mayReturnWireless(switches)) switches.returnWireless()
        }
    }

    private fun mayReturnWireless(switches: AdbSwitches) = switches.usb || WirelessLink.runningAs() == null

    suspend fun tidy(context: Context) = lock.withLock {
        val switches = AdbSwitches(context)
        if (mayReturnWireless(switches)) switches.returnWireless()
    }

    private suspend fun staysOn(switches: AdbSwitches, waitMs: Long): Boolean {
        delay(HOLD_MS)
        return withTimeoutOrNull(waitMs) {
            while (!switches.wireless) delay(STEP_MS)
            true
        } ?: false
    }

    private suspend fun connect(context: Context): Outcome {
        val key = AdbKey.get(context)
        var launched: Outcome? = null
        withTimeoutOrNull(FIND_MS) {
            launched = AdbPorts.watch(context, AdbPorts.CONNECT).mapNotNull { port -> attempt(context, port, key) }.firstOrNull()
        }
        return launched ?: Outcome.NOT_FOUND
    }

    private suspend fun attempt(context: Context, port: Int, key: AdbKey): Outcome? = try {
        AdbConnection.open(port, key).use { adb ->
            if (WirelessLink.launchThrough(context) { command, input -> adb.run(command, input) }) Outcome.STARTED else Outcome.FAILED
        }
    } catch (e: AdbRefused) {
        Log.w(TAG, "the key was refused", e)
        WirelessPrefs.get(context).paired = false
        Outcome.NOT_PAIRED
    } catch (e: IOException) {
        Log.w(TAG, "port $port did not work", e)
        null
    }

    private suspend fun settle(context: Context, switches: AdbSwitches) {
        if (!switches.writable) runCatching { WirelessLink.capture(HOLD_MS).allowSettings() }
        switches.keepUsbOn()
        if (WirelessPrefs.get(context).startByItself) switches.keepPairing()
    }
}
