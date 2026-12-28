package app.shizutalk.security

import android.app.Activity
import android.app.Notification
import android.content.Context
import android.content.SharedPreferences
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import app.shizutalk.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object LockPolicy {
    const val IMMEDIATELY = 0L
    const val ONE_MINUTE = 60_000L
    const val FIVE_MINUTES = 300_000L
    const val RETURN_GRACE = 180_000L
    const val LAUNCH_WINDOW = 3_000L
    val choices = listOf(IMMEDIATELY, ONE_MINUTE, FIVE_MINUTES)

    fun shouldLock(enabled: Boolean, backgroundAt: Long?, now: Long, afterMs: Long, leftForApp: Boolean = false): Boolean =
        enabled && backgroundAt != null && now - backgroundAt >= if (leftForApp) maxOf(afterMs, RETURN_GRACE) else afterMs

    fun leftForApp(launchedAt: Long?, stoppedAt: Long): Boolean =
        launchedAt != null && stoppedAt - launchedAt in 0..LAUNCH_WINDOW
}

class AppLock private constructor(private val prefs: SharedPreferences) {
    companion object {
        const val AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL

        @Volatile private var instance: AppLock? = null
        fun get(context: Context): AppLock = instance ?: synchronized(this) {
            instance ?: AppLock(context.applicationContext.getSharedPreferences("lock", Context.MODE_PRIVATE)).also { instance = it }
        }

        fun available(context: Context): Boolean =
            context.getSystemService(BiometricManager::class.java)?.canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    private val _locked = MutableStateFlow(prefs.getBoolean("enabled", false))
    val locked: StateFlow<Boolean> = _locked
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    @Volatile private var backgroundAt: Long? = null
    @Volatile private var authenticating = false
    @Volatile private var autoPrompted = false
    @Volatile private var launchedAt: Long? = null
    @Volatile private var leftForApp = false

    val enabled: Boolean get() = prefs.getBoolean("enabled", false)

    var lockAfterMs: Long
        get() = prefs.getLong("lockAfterMs", LockPolicy.IMMEDIATELY).takeIf { it in LockPolicy.choices } ?: LockPolicy.IMMEDIATELY
        set(v) { prefs.edit().putLong("lockAfterMs", v).apply(); _version.value++ }

    var hideRecents: Boolean
        get() = prefs.getBoolean("hideRecents", false)
        set(v) { prefs.edit().putBoolean("hideRecents", v).apply(); _version.value++ }

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        if (!on) _locked.value = false
        backgroundAt = null
        _version.value++
    }

    fun onLaunch() {
        launchedAt = SystemClock.elapsedRealtime()
    }

    fun onBackground(changingConfigurations: Boolean) {
        if (authenticating || changingConfigurations) return
        autoPrompted = false
        val now = SystemClock.elapsedRealtime()
        leftForApp = LockPolicy.leftForApp(launchedAt, now)
        launchedAt = null
        if (enabled) backgroundAt = now
    }

    fun claimAutoPrompt(): Boolean {
        if (autoPrompted) return false
        autoPrompted = true
        return true
    }

    fun onForeground() {
        if (LockPolicy.shouldLock(enabled, backgroundAt, SystemClock.elapsedRealtime(), lockAfterMs, leftForApp)) _locked.value = true
        backgroundAt = null
        leftForApp = false
    }

    fun applyWindow(activity: Activity) {
        val hide = hideRecents
        activity.setRecentsScreenshotEnabled(!(hide || enabled))
        if (hide) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun authenticate(activity: Activity, title: String, onResult: (Boolean) -> Unit) {
        if (authenticating) return
        authenticating = true
        val prompt = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authenticating = false
                backgroundAt = null
                onResult(true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authenticating = false
                backgroundAt = null
                onResult(false)
            }
        }
        try {
            prompt.authenticate(CancellationSignal(), activity.mainExecutor, callback)
        } catch (e: Exception) {
            authenticating = false
            onResult(false)
        }
    }

    fun unlock() {
        _locked.value = false
    }

    fun redact(context: Context, n: Notification): Notification {
        if (!enabled) return n
        val b = Notification.Builder(context, n.channelId)
            .setSmallIcon(n.smallIcon)
            .setContentTitle(context.getString(R.string.lock_notification_title))
            .setContentText(context.getString(R.string.lock_notification_text))
            .setContentIntent(n.contentIntent)
            .setAutoCancel(n.flags and Notification.FLAG_AUTO_CANCEL != 0)
            .setOnlyAlertOnce(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
        n.actions?.let { actions ->
            b.setActions(*actions.map { Notification.Action.Builder(it).setAuthenticationRequired(true).build() }.toTypedArray())
        }
        return b.build()
    }
}
