package app.shizutalk.shell

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import app.shizutalk.BuildConfig

class CallModeEdge {
    private var on = false

    fun next(mode: Int): Boolean? {
        val now = mode == AudioManager.MODE_IN_COMMUNICATION
        if (now == on) return null
        on = now
        return now
    }

    fun undo() {
        on = !on
    }
}

class CallModeWatch(context: Context, private val user: Int) {
    companion object {
        private const val TAG = "ShizuTalkCalls"
        private const val BEGIN_MS = 800L
        private const val END_MS = 1_000L
        private const val AGAIN_MS = 1_500L
        private const val TRIES = 4
        const val ACTION = "app.shizutalk.action.APP_CALL"
        const val ON = "on"
        private const val RECEIVER = "app.shizutalk.calls.AppCallReceiver"

        fun command(user: Int, on: Boolean): String =
            "am broadcast --user $user --receiver-foreground -n ${BuildConfig.APPLICATION_ID}/$RECEIVER -a $ACTION --ez $ON $on"
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val edge = CallModeEdge()
    private var tries = 0
    private val handler = Handler(HandlerThread("shizutalk-calls").apply { start() }.looper)
    private val settle = Runnable {
        val on = edge.next(audio.mode) ?: return@Runnable
        Log.i(TAG, if (on) "an app call began" else "the app call ended")
        if (ShellCommands.run(command(user, on)) != null) {
            tries = 0
            return@Runnable
        }
        edge.undo()
        if (++tries < TRIES) again()
    }

    private fun again() {
        handler.postDelayed(settle, AGAIN_MS)
    }

    init {
        audio.addOnModeChangedListener({ handler.post(it) }) { mode ->
            handler.removeCallbacks(settle)
            tries = 0
            handler.postDelayed(settle, if (mode == AudioManager.MODE_IN_COMMUNICATION) BEGIN_MS else END_MS)
        }
        handler.postDelayed(settle, BEGIN_MS)
        Log.i(TAG, "watching for app calls")
    }
}
