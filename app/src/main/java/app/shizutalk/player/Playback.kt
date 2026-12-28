package app.shizutalk.player

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import app.shizutalk.R
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Recordings
import app.shizutalk.data.Settings
import app.shizutalk.security.AppLock
import app.shizutalk.ui.formatDateTime

@OptIn(UnstableApi::class)
object Playback {
    val SPEEDS = floatArrayOf(1f, 1.25f, 1.5f, 2f)

    private val media = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build()
    private val voice = AudioAttributes.Builder().setUsage(C.USAGE_VOICE_COMMUNICATION).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build()
    private val sides = SidesProcessor()
    private var exo: ExoPlayer? = null
    private var enhancer: LoudnessEnhancer? = null
    private var stamp: String? = null
    var onEarpiece = false
        private set
    @Volatile var loadedCall: String? = null
        private set

    val current: ExoPlayer? get() = exo

    fun loadedId(): String? = exo?.currentMediaItem?.mediaId

    fun isPlaying(id: String? = null): Boolean {
        val p = exo ?: return false
        return p.isPlaying && (id == null || p.currentMediaItem?.mediaId == id)
    }

    fun player(context: Context): ExoPlayer = exo ?: build(context.applicationContext).also { exo = it }

    private fun build(context: Context): ExoPlayer {
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf<AudioProcessor>(sides)).build()
        }
        val settings = Settings.get(context)
        val p = ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(media, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        p.setPlaybackSpeed(settings.playbackSpeed)
        p.skipSilenceEnabled = settings.skipSilence
        p.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) = attachEnhancer(context, audioSessionId)

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    p.playWhenReady = false
                    p.seekTo(0)
                }
            }
        })
        attachEnhancer(context, p.audioSessionId)
        return p
    }

    private fun attachEnhancer(context: Context, sessionId: Int) {
        runCatching { enhancer?.release() }
        enhancer = null
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        enhancer = runCatching {
            LoudnessEnhancer(sessionId).apply {
                setTargetGain(Settings.get(context).playbackBoostDb * 100)
                enabled = true
            }
        }.getOrNull()
    }

    fun setBoost(context: Context, db: Int) {
        Settings.get(context).playbackBoostDb = db
        runCatching { enhancer?.setTargetGain(db * 100) }
    }

    fun load(context: Context, call: CallRecord) {
        val p = player(context)
        val file = CallStore.audio(call)
        val next = "${call.id}:${Recordings.playUri(call)}:${file.length()}:${file.lastModified()}:${call.durationMs}"
        if (p.currentMediaItem?.mediaId == call.id && stamp == next) {
            applySides(context, call)
            return
        }
        stamp = next
        val metadata = MediaMetadata.Builder()
            .setTitle(if (AppLock.get(context).enabled) context.getString(R.string.app_name) else call.title)
            .setArtist(formatDateTime(context, call.startedAt))
            .build()
        loadedCall = call.id
        p.setMediaItem(MediaItem.Builder().setMediaId(call.id).setUri(Recordings.playUri(call)).setMediaMetadata(metadata).build())
        p.prepare()
        applySides(context, call)
    }

    fun applySides(context: Context, call: CallRecord) {
        if (loadedId() != call.id) return
        val settings = Settings.get(context)
        val stereo = call.channels == 2
        sides.mix = SidesProcessor.shouldMix(stereo, settings.bothEars)
        val (l, r) = if (stereo && settings.evenSides) SideLevels.gains(call.sideBalanceDb) else 1f to 1f
        sides.gainLeft = l
        sides.gainRight = r
    }

    fun play(context: Context, call: CallRecord, fromMs: Long? = null) {
        load(context, call)
        val p = player(context)
        if (fromMs != null) p.seekTo(fromMs)
        else if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
        p.play()
        runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
    }

    fun seek(context: Context, call: CallRecord, toMs: Long) {
        load(context, call)
        player(context).seekTo(toMs.coerceAtLeast(0L))
    }

    fun pause() {
        exo?.pause()
    }

    fun setSpeed(context: Context, speed: Float) {
        Settings.get(context).playbackSpeed = speed
        exo?.setPlaybackSpeed(speed)
    }

    fun setSkipSilence(context: Context, on: Boolean) {
        Settings.get(context).skipSilence = on
        exo?.skipSilenceEnabled = on
    }

    fun leave(context: Context, id: String) {
        val p = exo ?: return
        if (p.currentMediaItem?.mediaId == id && !p.isPlaying) stop(context)
    }

    fun stop(context: Context, id: String? = null) {
        val p = exo ?: return
        if (id != null && p.currentMediaItem?.mediaId != id) return
        if (onEarpiece) earpiece(context, false)
        p.stop()
        p.clearMediaItems()
        stamp = null
        loadedCall = null
        runCatching { context.stopService(Intent(context, PlaybackService::class.java)) }
    }

    fun earpiece(context: Context, on: Boolean) {
        val p = exo ?: return
        if (on == onEarpiece) return
        val am = context.getSystemService(AudioManager::class.java)
        if (on) {
            val device = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE } ?: return
            if (headset(am)) return
            onEarpiece = true
            p.setAudioAttributes(voice, false)
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            am.setCommunicationDevice(device)
        } else {
            onEarpiece = false
            am.clearCommunicationDevice()
            am.mode = AudioManager.MODE_NORMAL
            p.setAudioAttributes(media, true)
        }
    }

    private val HEADSETS = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID,
    )

    fun isHeadset(type: Int): Boolean = type in HEADSETS

    private fun headset(am: AudioManager): Boolean = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { isHeadset(it.type) }
}
