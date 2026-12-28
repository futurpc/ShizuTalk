package app.shizutalk.shell

import android.annotation.SuppressLint
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process

@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
internal object SystemEvents {
    private const val UID_OBSERVER = "android.app.IUidObserver"
    private const val LAUNCHER_APPS = "android.content.pm.ILauncherApps"
    private const val APPS_LISTENER = "android.content.pm.IOnAppsChangedListener"
    private const val STATE_AND_ACTIVE = 1 or (1 shl 3)
    private const val ANY_STATE = -1

    private val kept = mutableListOf<IBinder>()

    private class Listener(private val descriptor: String, private val heard: (Parcel) -> Unit) : Binder() {
        init {
            attachInterface(null, descriptor)
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
            if (getCallingUid() != Process.SYSTEM_UID) return false
            data.enforceInterface(descriptor)
            heard(data)
            return true
        }
    }

    private fun asInterface(type: String, binder: IBinder): Any =
        Class.forName("$type\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!

    fun appRuns(uid: Int, action: () -> Unit) {
        val listener = Listener(UID_OBSERVER) { if (it.readInt() == uid) action() }
        val manager = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)
        val type = Class.forName("android.app.IActivityManager")
        val observer = Class.forName(UID_OBSERVER)
        val target = asInterface(UID_OBSERVER, listener)
        val int = Int::class.javaPrimitiveType
        try {
            type.getMethod("registerUidObserverForUids", observer, int, int, String::class.java, IntArray::class.java)
                .invoke(manager, target, STATE_AND_ACTIVE, ANY_STATE, ShellAudioRecord.SHELL_PACKAGE, intArrayOf(uid))
        } catch (e: NoSuchMethodException) {
            type.getMethod("registerUidObserver", observer, int, int, String::class.java)
                .invoke(manager, target, STATE_AND_ACTIVE, ANY_STATE, ShellAudioRecord.SHELL_PACKAGE)
        }
        kept += listener
    }

    fun packagesChanged(action: () -> Unit) {
        val listener = Listener(APPS_LISTENER) { action() }
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "launcherapps") as IBinder
        Class.forName(LAUNCHER_APPS)
            .getMethod("addOnAppsChangedListener", String::class.java, Class.forName(APPS_LISTENER))
            .invoke(asInterface(LAUNCHER_APPS, binder), ShellAudioRecord.SHELL_PACKAGE, asInterface(APPS_LISTENER, listener))
        kept += listener
    }
}
