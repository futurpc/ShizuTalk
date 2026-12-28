package app.shizutalk.calls

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import app.shizutalk.data.CallRules

object Buzz {
    fun started(context: Context) = play(context, longArrayOf(0, 70))

    fun stopped(context: Context) = play(context, longArrayOf(0, 45, 90, 45))

    private fun play(context: Context, pattern: LongArray) {
        if (!CallRules.get(context).vibrate) return
        runCatching {
            val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
            if (vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }
}
