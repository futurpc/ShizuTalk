package app.shizutalk.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import app.shizutalk.BuildConfig
import app.shizutalk.access.AccessStatus
import app.shizutalk.access.installedBuild
import app.shizutalk.shell.CaptureService
import app.shizutalk.shell.ICaptureService
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import kotlin.coroutines.resume

object ShizukuLink {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val DOWNLOAD_URL = "https://shizuku.rikka.app/download/"
    const val LEGACY_PERMISSION = "moe.shizuku.manager.permission.API_V23"
    private const val PERMISSION_REQUEST = 7001

    @Volatile private var service: ICaptureService? = null
    @Volatile private var connection: ServiceConnection? = null
    private val binding = Mutex()

    fun status(context: Context): AccessStatus {
        if (!binderAlive()) {
            return if (isInstalled(context)) AccessStatus.NOT_RUNNING else AccessStatus.NOT_INSTALLED
        }
        if (Shizuku.isPreV11() || Shizuku.getVersion() < 11) return AccessStatus.TOO_OLD
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return AccessStatus.NO_PERMISSION
        return AccessStatus.READY
    }

    fun runningAs(): String? = if (!binderAlive()) null else when (Shizuku.getUid()) {
        0 -> "root"
        2000 -> "adb"
        else -> "uid ${Shizuku.getUid()}"
    }

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun binderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    fun requestPermission(onResult: (Boolean) -> Unit) {
        if (!binderAlive()) return onResult(false)
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return onResult(true)
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode != PERMISSION_REQUEST) return
                Shizuku.removeRequestPermissionResultListener(this)
                onResult(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        Shizuku.requestPermission(PERMISSION_REQUEST)
    }

    fun listen(changed: () -> Unit) {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky { changed() }
            Shizuku.addBinderDeadListener { changed() }
        }
    }

    fun nudge(context: Context) {
        if (binderAlive()) return
        runCatching { ShizukuProvider.requestBinderForNonProviderProcess(context.applicationContext) }
    }

    suspend fun awaitBinder(timeoutMs: Long = 3_000, context: Context? = null): Boolean {
        if (binderAlive()) return true
        context?.let { nudge(it) }
        return try {
            withTimeout(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    val listener = object : Shizuku.OnBinderReceivedListener {
                        override fun onBinderReceived() {
                            Shizuku.removeBinderReceivedListener(this)
                            if (cont.isActive) cont.resume(true)
                        }
                    }
                    Shizuku.addBinderReceivedListenerSticky(listener)
                    cont.invokeOnCancellation { Shizuku.removeBinderReceivedListener(listener) }
                }
            }
        } catch (e: TimeoutCancellationException) {
            false
        }
    }

    private fun args(context: Context) = Shizuku.UserServiceArgs(ComponentName(context.packageName, CaptureService::class.java.name))
        .daemon(true)
        .processNameSuffix("capture")
        .debuggable(BuildConfig.DEBUG)
        .version(installedBuild(context))
        .tag("capture")

    suspend fun capture(context: Context, timeoutMs: Long = 8_000): ICaptureService {
        service?.let { if (it.asBinder().pingBinder()) return it }
        return binding.withLock { service?.takeIf { it.asBinder().pingBinder() } ?: bind(context, timeoutMs) }
    }

    private suspend fun bind(context: Context, timeoutMs: Long): ICaptureService {
        if (!awaitBinder(context = context)) throw IllegalStateException("Shizuku is not running")
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            throw IllegalStateException("ShizuTalk is not allowed in Shizuku")
        }
        return withTimeout(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val fresh = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        if (binder == null || !binder.pingBinder()) return
                        val s = ICaptureService.Stub.asInterface(binder)
                        service = s
                        if (cont.isActive) cont.resume(s)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        service = null
                    }
                }
                connection?.let { old -> runCatching { Shizuku.unbindUserService(args(context), old, false) } }
                connection = fresh
                Shizuku.bindUserService(args(context), fresh)
            }
        }
    }

    fun shutdown(context: Context) {
        if (!binderAlive()) return
        try {
            Shizuku.unbindUserService(args(context), null, true)
        } catch (_: Throwable) {
        }
        service = null
        connection = null
    }
}
