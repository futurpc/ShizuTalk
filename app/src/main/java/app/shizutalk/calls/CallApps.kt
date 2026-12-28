package app.shizutalk.calls

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.telecom.ConnectionService
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import app.shizutalk.calls.CallAppRules.Verdict
import app.shizutalk.data.AppKey
import app.shizutalk.data.CallRules
import app.shizutalk.data.CallStore
import app.shizutalk.data.RecordRules
import app.shizutalk.data.Settings
import app.shizutalk.shell.CallNotice
import app.shizutalk.shell.ICaptureService
import app.shizutalk.access.Access
import app.shizutalk.work.CallService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

object CallApps {
    private const val TAG = "CallApps"
    private const val READ_MS = 2_500L
    private val WAITS = longArrayOf(0, 1_000, 2_000, 3_000, 5_000)
    private val NAME_WAITS = longArrayOf(0, 1_500, 3_000, 6_000)
    private const val MISS_MS = 30_000L
    private const val DECIDE_MS = 3_000L
    private val APP_CLONES = setOf(95, 999)
    private val DECIDE_WAITS = longArrayOf(0, 750)

    private val guard = CoroutineExceptionHandler { _, t -> runCatching { Log.w(TAG, "call app lookup failed", t) } }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + guard)
    private val watches = ConcurrentHashMap<String, Job>()
    private val discards = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var lastChoices: Choices? = null
    private val names = Lookups<String>(MISS_MS)
    private val icons = Lookups<Bitmap>(MISS_MS)

    class Icon(val bitmap: Bitmap?)

    data class Choices(val personal: List<String>, val work: List<String>) {
        val all: List<AppKey> get() = personal.map { AppKey(it) } + work.map { AppKey(it, work = true) }
    }

    internal class Lookups<T : Any>(private val missMs: Long, private val clock: () -> Long = { System.currentTimeMillis() }) {
        private class Entry<T : Any>(val value: T?, val at: Long)

        private val map = ConcurrentHashMap<String, Entry<T>>()

        private fun fresh(key: String): Entry<T>? = map[key]?.takeIf { it.value != null || clock() - it.at < missMs }

        fun known(key: String): Boolean = fresh(key) != null

        fun peek(key: String): T? = fresh(key)?.value

        fun get(key: String, load: () -> T?): T? {
            fresh(key)?.let { return it.value }
            val value = load()
            map[key] = Entry(value, clock())
            return value
        }
    }

    internal suspend fun retry(waits: LongArray, step: suspend () -> Boolean) {
        for (wait in waits) {
            delay(wait)
            val done = try {
                step()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                runCatching { Log.w(TAG, "call app lookup failed", t) }
                false
            }
            if (done) return
        }
    }

    fun watch(context: Context, id: String, number: String?, discardable: Boolean = false) {
        if (!number.isNullOrBlank()) return
        try {
            val app = context.applicationContext
            val job = scope.launch(start = CoroutineStart.LAZY) {
                retry(WAITS) { attempt(app, id, discardable) }
                retry(NAME_WAITS) { nameCaller(app, id) }
            }
            watches[id] = job
            job.invokeOnCompletion { watches.remove(id, job) }
            job.start()
        } catch (t: Throwable) {
            runCatching { Log.w(TAG, "call app lookup did not start", t) }
        }
    }

    private suspend fun attempt(context: Context, id: String, discardable: Boolean): Boolean {
        if (Settings.get(context).activeCallId != id) return true
        val verdict = look(context)
        if (verdict is Verdict.App) {
            Log.i(TAG, "$id is a call in ${verdict.packageName}")
            CallStore.update(id) { if (it.appPackage == verdict.packageName) it else it.copy(appPackage = verdict.packageName) }
            if (discardable && RecordRules.appOff(null, keyOf(context, verdict), CallRules.get(context).offApps)) discard(context, id, verdict.packageName)
        }
        return verdict != Verdict.Unknown
    }

    private suspend fun nameCaller(context: Context, id: String): Boolean {
        if (Settings.get(context).activeCallId != id || discarding(id)) return true
        val packageName = CallStore.get(id)?.appPackage ?: return true
        if (!CallNotice.isPackage(packageName)) return true
        val notices = CallerName.parse(shell(context) { it.callNotice(packageName) }.orEmpty())
        val found = CallerName.pick(notices, name(context, packageName)) { CallLogLookup.isContactName(context, it) } ?: return false
        CallStore.update(id) { if (it.appPackage == packageName && it.number.isNullOrBlank() && it.name.isNullOrBlank()) it.copy(name = found) else it }
        Log.i(TAG, "$id has a caller name")
        return true
    }

    internal fun discard(context: Context, id: String, packageName: String) {
        if (!discards.add(id)) return
        Log.i(TAG, "$id is in $packageName, which is not recorded, so the recording stops and is discarded")
        FloatingButton.hide(context)
        try {
            CallService.stopRecording(context)
        } catch (e: Exception) {
            scope.launch { Recorder.stop(context) }
        }
    }

    fun discarding(id: String): Boolean = id in discards

    fun discarded(id: String): Boolean = discards.remove(id)

    fun anyOff(context: Context): Boolean = CallRules.get(context).anyAppOff { installed(context, it) }

    suspend fun settle(id: String) {
        watches[id]?.cancelAndJoin()
    }

    suspend fun identify(context: Context): AppKey? {
        val app = context.applicationContext
        var found: AppKey? = null
        withTimeoutOrNull(DECIDE_MS) {
            retry(DECIDE_WAITS) {
                val verdict = look(app)
                if (verdict is Verdict.App) found = keyOf(app, verdict)
                verdict != Verdict.Unknown
            }
        }
        Log.i(TAG, "call without a number, app ${found ?: "unknown"}")
        return found
    }

    private fun keyOf(context: Context, app: Verdict.App): AppKey {
        val profile = workProfile(context) ?: return AppKey(app.packageName)
        val work = profile == userHandle(app.user) || (personal(context, app.packageName) == null && inProfile(context, app.packageName, profile) != null)
        return AppKey(app.packageName, work)
    }

    private fun callServices(context: Context): List<String> = try {
        context.packageManager.queryIntentServices(Intent(ConnectionService.SERVICE_INTERFACE), PackageManager.ResolveInfoFlags.of(0))
            .mapNotNull { it.serviceInfo?.packageName }
    } catch (e: RuntimeException) {
        emptyList()
    }

    fun choices(context: Context): Choices {
        val services = callServices(context)
        val ignored = ignored(context)
        fun list(services: List<String>, work: Boolean) =
            CallAppRules.choices(CallAppNames.knownPackages(), services, { installed(context, AppKey(it, work)) }, ignored) { name(context, it) }
        return Choices(list(services, work = false), if (workProfile(context) == null) emptyList() else list(emptyList(), work = true))
            .also { lastChoices = it }
    }

    fun cachedChoices(): Choices? = lastChoices

    fun makesCalls(context: Context, packageName: String): Boolean =
        packageName in CallAppNames.knownPackages() || packageName in callServices(context)

    private fun installed(context: Context, app: AppKey): Boolean {
        val work = workProfile(context)
        if (app.work) return work != null && inProfile(context, app.packageName, work)?.enabled == true
        return personal(context, app.packageName)?.enabled == true ||
            otherProfiles(context).any { it != work && inProfile(context, app.packageName, it)?.enabled == true }
    }

    private fun personal(context: Context, packageName: String): ApplicationInfo? =
        found { context.packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0)) }

    private fun inProfile(context: Context, packageName: String, profile: UserHandle): ApplicationInfo? =
        found { context.getSystemService(LauncherApps::class.java).getApplicationInfo(packageName, 0, profile) }

    private fun copies(context: Context, packageName: String): Sequence<ApplicationInfo> = sequence {
        personal(context, packageName)?.let { yield(it) }
        for (profile in otherProfiles(context)) inProfile(context, packageName, profile)?.let { yield(it) }
    }

    private fun userHandle(user: Int): UserHandle = UserHandle.getUserHandleForUid(user * CallAppRules.PER_USER_RANGE)

    private fun workProfile(context: Context): UserHandle? = otherProfiles(context).firstOrNull { profile ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            found { context.getSystemService(LauncherApps::class.java).getLauncherUserInfo(profile) }?.userType == UserManager.USER_TYPE_PROFILE_MANAGED
        } else {
            APP_CLONES.none { userHandle(it) == profile }
        }
    }

    fun workLabel(context: Context, name: String): String =
        workProfile(context)?.let { found { context.packageManager.getUserBadgedLabel(name, it).toString() } } ?: name

    private fun otherProfiles(context: Context): List<UserHandle> =
        found { context.getSystemService(LauncherApps::class.java).profiles }.orEmpty() - Process.myUserHandle()

    private fun <T : Any> found(read: () -> T?): T? = try {
        read()
    } catch (e: PackageManager.NameNotFoundException) {
        null
    } catch (e: RuntimeException) {
        null
    }

    fun afterCall(context: Context, detected: String?, startedWithNumber: Boolean, log: CallLogLookup.Entry?, recordingStart: Long): CallAppRules.Outcome = try {
        val logged = log?.let { CallAppRules.Logged(it.number, it.component, it.date, it.durationSec) }
        CallAppRules.afterCall(detected, startedWithNumber, logged, recordingStart, ignored(context))
    } catch (t: Throwable) {
        CallAppRules.Outcome(null, true)
    }

    private suspend fun look(context: Context): Verdict {
        val audio = shell(context) { it.audioState() }.orEmpty()
        val telecom = shell(context) { it.telecomState() }.orEmpty()
        if (audio.isBlank() && telecom.isBlank()) return Verdict.Unknown
        return CallAppRules.decide(CallAppDump.audio(audio), CallAppDump.telecom(telecom), ignored(context)) { uid -> packagesFor(context, uid) }
    }

    private suspend fun shell(context: Context, read: (ICaptureService) -> String?): String? = withTimeoutOrNull(READ_MS) {
        val service = Access.capture(context, READ_MS)
        scope.async { read(service) }.await()
    }

    internal fun packagesFor(context: Context, uid: Int): List<String> =
        found { context.packageManager.getPackagesForUid(uid)?.toList() } ?: profilePackagesFor(context, uid)

    private fun profilePackagesFor(context: Context, uid: Int): List<String> {
        val profile = otherProfiles(context).find { it == UserHandle.getUserHandleForUid(uid) } ?: return emptyList()
        val apps = found { context.getSystemService(LauncherApps::class.java).getActivityList(null, profile) }.orEmpty()
        return apps.map { it.applicationInfo }.filter { it.uid == uid }.map { it.packageName }.distinct()
    }

    private fun ignored(context: Context): (String) -> Boolean {
        val telecom = context.getSystemService(TelecomManager::class.java)
        val dialers = setOfNotNull(
            runCatching { telecom?.defaultDialerPackage }.getOrNull(),
            runCatching { telecom?.systemDialerPackage }.getOrNull(),
        )
        val own = context.packageName
        return { pkg -> CallAppRules.isSystem(pkg, own) || pkg in dialers }
    }

    fun name(context: Context, packageName: String): String =
        names.get(packageName) { label(context, packageName) } ?: CallAppNames.fallback(packageName)

    private fun label(context: Context, packageName: String): String? = copies(context, packageName).firstNotNullOfOrNull { app ->
        found { context.packageManager.getApplicationLabel(app).toString().trim() }?.takeIf { it.isNotEmpty() && it != packageName }
    }

    fun cachedIcon(packageName: String, sizePx: Int): Icon? =
        "$packageName@$sizePx".let { key -> if (icons.known(key)) Icon(icons.peek(key)) else null }

    fun icon(context: Context, packageName: String, sizePx: Int): Icon = Icon(
        icons.get("$packageName@$sizePx") {
            copies(context, packageName).firstNotNullOfOrNull { app ->
                found { context.packageManager.getApplicationIcon(app).toBitmap(sizePx, sizePx) }
            }
        },
    )
}
