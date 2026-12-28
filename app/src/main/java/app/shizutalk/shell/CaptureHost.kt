package app.shizutalk.shell

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.os.UserHandle
import android.util.Log
import app.shizutalk.BuildConfig
import app.shizutalk.access.installedBuild
import app.shizutalk.wireless.Handover
import java.io.File
import kotlin.system.exitProcess

@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
class CaptureHost private constructor(private val context: Context, private val appUid: Int, private val token: String) {
    companion object {
        private const val TAG = "ShizuTalkAccess"
        private const val GONE_CHECK_MS = 30_000L
        private const val RETRY_MS = 1_000L
        private const val TRIES = 5

        @JvmStatic
        fun main(args: Array<String>) {
            val token = System.getenv(Handover.TOKEN_ENV)
            val uid = System.getenv(Handover.UID_ENV)?.toIntOrNull()
            if (!Handover.isToken(token) || token == null || uid == null || Process.myUid() != Process.SHELL_UID) exitProcess(1)
            @Suppress("DEPRECATION")
            Looper.prepareMainLooper()
            val system = ShellAudioRecord.systemContext() ?: exitProcess(2)
            CaptureHost(forUser(system, uid), uid, token).run()
            Looper.loop()
        }

        private fun forUser(system: Context, uid: Int): Context = runCatching {
            Context::class.java.getMethod("createContextAsUser", UserHandle::class.java, Int::class.javaPrimitiveType)
                .invoke(system, UserHandle.getUserHandleForUid(uid), 0) as Context
        }.getOrDefault(system)
    }

    private inner class OwnAppOnly(context: Context) : CaptureService(context) {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (Binder.getCallingUid() != appUid) throw SecurityException("Only ShizuTalk may use this service")
            return super.onTransact(code, data, reply, flags)
        }

        override fun relaunch(token: String?): Boolean {
            if (token == null || !Handover.isToken(token)) return false
            val apk = apk() ?: return false
            return ShellCommands.run(Handover.command(appUid, apk.path, CaptureHost::class.java.name), input = "$token\n") != null
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val user = appUid / OwnRights.PER_USER_RANGE
    private val authority = Handover.authority(BuildConfig.APPLICATION_ID)
    private val build = installedBuild(context)
    private val service = OwnAppOnly(appContext())
    private var app: IBinder? = null
    private var tries = 0

    private fun appContext(): Context = runCatching {
        context.createPackageContext(BuildConfig.APPLICATION_ID, Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY)
    }.getOrDefault(context)

    private fun run() {
        runCatching { SystemEvents.appRuns(appUid) { main.post(::appRuns) } }.onFailure { Log.w(TAG, "cannot see the app start", it) }
        runCatching { SystemEvents.packagesChanged { main.post(::packagesChanged) } }.onFailure { Log.w(TAG, "cannot see package changes", it) }
        hand.run()
    }

    private fun appRuns() {
        if (app?.pingBinder() == true) return
        tries = 0
        main.removeCallbacks(hand)
        hand.run()
    }

    private fun packagesChanged() {
        main.removeCallbacks(check)
        main.postDelayed(check, GONE_CHECK_MS)
    }

    private val check = Runnable { if (apk() == null) leave("the app is gone") }

    private val hand = object : Runnable {
        override fun run() {
            val answer = runCatching { offer() }.onFailure { Log.w(TAG, "the app did not answer", it) }.getOrNull()
            when {
                answer == null -> if (++tries < TRIES) main.postDelayed(this, RETRY_MS)
                !answer.getBoolean(Handover.ACCEPTED) -> leave("not wanted")
                else -> app = answer.getBinder(Handover.APP)
            }
        }
    }

    private fun offer(): Bundle? {
        val manager = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
        val type = Class.forName("android.app.IActivityManager")
        val holder = Binder()
        val int = Int::class.javaPrimitiveType
        val found = type.getMethod("getContentProviderExternal", String::class.java, int, IBinder::class.java, String::class.java)
            .invoke(manager, authority, user, holder, TAG) ?: return null
        try {
            val provider = found.javaClass.getField("provider").get(found) ?: return null
            val extras = Bundle().apply {
                putBinder(Handover.BINDER, service)
                putInt(Handover.BUILD, build)
                putBoolean(Handover.RECORDING, service.isRecording)
            }
            val source = AttributionSource.Builder(Process.SHELL_UID).setPackageName(ShellAudioRecord.SHELL_PACKAGE).build()
            return Class.forName("android.content.IContentProvider")
                .getMethod("call", AttributionSource::class.java, String::class.java, String::class.java, String::class.java, Bundle::class.java)
                .invoke(provider, source, authority, Handover.METHOD, token, extras) as Bundle?
        } finally {
            runCatching {
                type.getMethod("removeContentProviderExternalAsUser", String::class.java, IBinder::class.java, int).invoke(manager, authority, holder, user)
            }
        }
    }

    private fun apk(): File? = runCatching { File(context.packageManager.getApplicationInfo(BuildConfig.APPLICATION_ID, 0).sourceDir) }.getOrNull()

    private fun leave(reason: String) {
        Log.i(TAG, "leaving: $reason")
        service.destroy()
    }
}
