package app.shizutalk.shell

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import kotlin.concurrent.thread

@SuppressLint("PrivateApi", "MissingPermission", "SoonBlockedPrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
class PlaybackSide private constructor(private val record: AudioRecord, private val policy: Any) : Side {
    private val chunk = ShortArray(CallCapture.FRAME * 4)
    private val mono = ShortArray(CallCapture.FRAME * 2)
    private val queue = SampleQueue(CallCapture.RATE / 4, CallCapture.FRAME * 3)

    override fun read(out: ShortArray): Boolean {
        while (true) {
            val n = record.read(chunk, 0, chunk.size, AudioRecord.READ_NON_BLOCKING)
            if (n < 2) break
            for (i in 0 until n / 2) mono[i] = ((chunk[2 * i] + chunk[2 * i + 1]) / 2).toShort()
            queue.add(mono, n / 2)
        }
        return queue.take(out)
    }

    override fun close() {
        runCatching { record.stop() }
        runCatching { record.release() }
        runCatching { unregister(policy) }
    }

    companion object {
        private const val TAG = "ShizuTalkCapture"
        private const val PLAYERS = 0
        private const val MATCH_USAGE = 1
        private const val LOOP_BACK_RENDER = 3
        private const val AUDIO_POLICY = "android.media.audiopolicy.AudioPolicy"

        fun open(context: Context?): PlaybackSide? {
            if (context == null) return null
            var policy: Any? = null
            var record: AudioRecord? = null
            return try {
                val ruleBuilder = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
                val rule = ruleBuilder.getConstructor().newInstance().let { b ->
                    ruleBuilder.getMethod("setTargetMixRole", Int::class.java).invoke(b, PLAYERS)
                    val voice = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).build()
                    ruleBuilder.getMethod("addMixRule", Int::class.java, Any::class.java).invoke(b, MATCH_USAGE, voice)
                    ruleBuilder.getMethod("voiceCommunicationCaptureAllowed", Boolean::class.java).invoke(b, true)
                    ruleBuilder.getMethod("build").invoke(b)!!
                }
                val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(CallCapture.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
                val mixBuilder = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
                val mix = mixBuilder.getConstructor(rule.javaClass).newInstance(rule).let { b ->
                    mixBuilder.getMethod("setFormat", AudioFormat::class.java).invoke(b, format)
                    mixBuilder.getMethod("setRouteFlags", Int::class.java).invoke(b, LOOP_BACK_RENDER)
                    mixBuilder.getMethod("build").invoke(b)!!
                }
                val policyBuilder = Class.forName("$AUDIO_POLICY\$Builder")
                policy = policyBuilder.getConstructor(Context::class.java).newInstance(context).let { b ->
                    policyBuilder.getMethod("addMix", mix.javaClass).invoke(b, mix)
                    policyBuilder.getMethod("build").invoke(b)!!
                }
                val register = AudioManager::class.java.getDeclaredMethod("registerAudioPolicyStatic", policy.javaClass)
                register.isAccessible = true
                val result = register.invoke(null, policy) as Int
                check(result == 0) { "policy refused: $result" }
                record = sink(context, policy, mix, format) ?: error("no sink")
                record.startRecording()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "sink did not start" }
                PlaybackSide(record, policy)
            } catch (t: Throwable) {
                Log.w(TAG, "playback side failed", t.cause ?: t)
                runCatching { record?.release() }
                policy?.let { p -> runCatching { unregister(p) } }
                null
            }
        }

        private fun sink(context: Context, policy: Any, mix: Any, format: AudioFormat): AudioRecord? {
            val own = runCatching {
                val attributes = AudioAttributes.Builder()
                AudioAttributes.Builder::class.java.getMethod("setInternalCapturePreset", Int::class.java)
                    .invoke(attributes, MediaRecorder.AudioSource.REMOTE_SUBMIX)
                val tag = AudioAttributes.Builder::class.java.getMethod("addTag", String::class.java)
                tag.invoke(attributes, "addr=" + mix.javaClass.getMethod("getRegistration").invoke(mix))
                tag.invoke(attributes, "fixedVolume")
                val b = AudioRecord.Builder()
                AudioRecord.Builder::class.java.getMethod("setAudioAttributes", AudioAttributes::class.java).invoke(b, attributes.build())
                b.setAudioFormat(AudioFormat.Builder(format).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build())
                    .setBufferSizeInBytes(CallCapture.RATE)
                    .setContext(context)
                    .build()
            }.onFailure { Log.w(TAG, "own sink failed", it.cause ?: it) }.getOrNull()
            if (own?.state == AudioRecord.STATE_INITIALIZED) return own
            own?.release()
            val made = policy.javaClass.getMethod("createAudioRecordSink", mix.javaClass).invoke(policy, mix) as? AudioRecord
            if (made?.state == AudioRecord.STATE_INITIALIZED) return made
            made?.release()
            return null
        }

        private fun unregister(policy: Any) {
            AudioManager::class.java.getDeclaredMethod("unregisterAudioPolicyAsyncStatic", policy.javaClass)
                .apply { isAccessible = true }.invoke(null, policy)
        }
    }
}

interface Side {
    fun read(out: ShortArray): Boolean
    fun close()
}

class MicSide private constructor(private val record: AudioRecord) : Side {
    private val chunk = ShortArray(CallCapture.FRAME * 2)
    private val queue = SampleQueue(CallCapture.RATE / 4, CallCapture.FRAME * 3)

    override fun read(out: ShortArray): Boolean {
        while (true) {
            val n = record.read(chunk, 0, chunk.size, AudioRecord.READ_NON_BLOCKING)
            if (n <= 0) break
            queue.add(chunk, n)
        }
        return queue.take(out)
    }

    override fun close() {
        runCatching { record.stop() }
        runCatching { record.release() }
    }

    companion object {
        @SuppressLint("MissingPermission")
        fun open(context: Context?, source: Int): MicSide? = runCatching {
            val b = AudioRecord.Builder()
                .setAudioSource(source)
                .setPrivacySensitive(false)
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(CallCapture.RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
                )
                .setBufferSizeInBytes(CallCapture.RATE)
            if (context != null) b.setContext(context)
            val r = b.build()
            r.startRecording()
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                r.release()
                null
            } else {
                MicSide(r)
            }
        }.onFailure { Log.w("ShizuTalkCapture", "microphone $source failed", it) }.getOrNull()
    }
}

class InternetCall(context: Context?, private val alive: () -> Boolean) {
    private val audio = runCatching { context?.getSystemService(AudioManager::class.java) }.getOrNull()
    @Volatile private var mode = AudioManager.MODE_NORMAL

    init {
        thread(isDaemon = true, name = "shizutalk-mode") {
            while (alive()) {
                mode = runCatching { audio?.mode }.getOrNull() ?: AudioManager.MODE_NORMAL
                SystemClock.sleep(300)
            }
        }
    }

    fun now(): Boolean = mode == AudioManager.MODE_IN_COMMUNICATION

    override fun toString(): String = "mode=$mode"
}
