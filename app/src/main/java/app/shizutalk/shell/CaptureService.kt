package app.shizutalk.shell

import android.content.Context
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import app.shizutalk.BuildConfig
import kotlin.system.exitProcess

open class CaptureService : ICaptureService.Stub {
    private companion object {
        const val RETIRE_MS = 200L
    }

    private val context: Context?
    private var capture: CallCapture? = null
    private var retired = false
    private var calls: CallModeWatch? = null

    @Suppress("unused")
    constructor() {
        context = null
    }

    @Suppress("unused")
    constructor(context: Context) {
        this.context = context
    }

    override fun destroy() {
        capture?.stop()
        exitProcess(0)
    }

    override fun start(out: ParcelFileDescriptor, mode: Int): String? = startWith(out, mode, null)

    @Synchronized
    override fun startWith(out: ParcelFileDescriptor, mode: Int, options: Bundle?): String? {
        check(!retired) { "Replaced by a newer service" }
        capture?.let { if (it.isRunning) it.stop() }
        val c = CallCapture(context, mode, out, options ?: Bundle())
        val error = c.start()
        capture = if (error == null) c else null
        return error
    }

    @Synchronized
    override fun stop(): Bundle {
        val c = capture ?: return Bundle().apply { putString(CaptureStats.ERROR, "Not recording") }
        capture = null
        return c.stop()
    }

    @Synchronized
    override fun retire(): Boolean {
        if (capture?.isRunning == true) return false
        if (!retired) {
            retired = true
            Thread {
                Thread.sleep(RETIRE_MS)
                exitProcess(0)
            }.start()
        }
        return true
    }

    override fun isRecording(): Boolean = capture?.isRunning == true

    override fun probe(): Bundle {
        val result = Bundle()
        result.putInt("uid", Process.myUid())
        val ctx = CallCapture.shellContext(context)
        val sources = mapOf(
            "voiceCall" to MediaRecorder.AudioSource.VOICE_CALL,
            "uplink" to MediaRecorder.AudioSource.VOICE_UPLINK,
            "downlink" to MediaRecorder.AudioSource.VOICE_DOWNLINK,
        )
        for ((name, source) in sources) {
            if (capture?.isRunning == true) {
                result.putString(name, "busy")
                continue
            }
            val r = CallCapture.open(ctx, source)
            if (r == null) {
                result.putString(name, "denied")
                continue
            }
            try {
                Thread.sleep(150)
                val buf = ShortArray(CallCapture.FRAME)
                val n = r.read(buf, 0, buf.size, AudioRecord.READ_NON_BLOCKING)
                result.putString(name, "ok:$n")
            } catch (e: Exception) {
                result.putString(name, "error:${e.message}")
            } finally {
                r.release()
            }
        }
        return result
    }

    override fun version(): Int = BuildConfig.VERSION_CODE

    override fun audioState(): String? = ShellCommands.run(CallState.AUDIO)

    override fun telecomState(): String? = ShellCommands.run(CallState.TELECOM)

    override fun callNotice(packageName: String?): String? = CallNotice.command(packageName)?.let(ShellCommands::run)

    override fun allowFloatingButton(): Boolean = ShellCommands.run(OwnRights.floatingButton(callingUser())) != null

    override fun allowSettings(): Boolean = ShellCommands.run(OwnRights.secureSettings(callingUser())) != null

    override fun relaunch(token: String?): Boolean = false

    @Synchronized
    override fun watchCalls() {
        if (calls != null) return
        calls = CallCapture.shellContext(context)?.let { CallModeWatch(it, callingUser()) }
    }

    private fun callingUser(): Int = Binder.getCallingUid() / OwnRights.PER_USER_RANGE
}
