package app.shizutalk.player

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.PowerManager

class Earpiece(private val context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val proximity: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val power = context.getSystemService(PowerManager::class.java)
    private val lock: PowerManager.WakeLock? =
        if (proximity != null && power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "ShizuTalk:earpiece").apply { setReferenceCounted(false) }
        } else {
            null
        }
    private val audio = context.getSystemService(AudioManager::class.java)
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (added.any { it.isSink && Playback.isHeadset(it.type) }) Playback.earpiece(context, false)
        }
    }
    private var active = false
    var near = false
        private set

    fun start() {
        if (active || proximity == null) return
        active = true
        sensors.registerListener(this, proximity, SensorManager.SENSOR_DELAY_NORMAL)
        audio.registerAudioDeviceCallback(devices, null)
        lock?.acquire(4 * 60 * 60 * 1000L)
    }

    fun stop() {
        if (!active) return
        active = false
        sensors.unregisterListener(this)
        audio.unregisterAudioDeviceCallback(devices)
        near = false
        Playback.earpiece(context, false)
        if (lock?.isHeld == true) lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val sensor = proximity ?: return
        val isNear = event.values[0] < sensor.maximumRange.coerceAtMost(5f)
        if (isNear == near) return
        near = isNear
        Playback.earpiece(context, isNear)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
