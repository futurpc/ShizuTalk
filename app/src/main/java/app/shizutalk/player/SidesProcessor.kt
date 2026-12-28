package app.shizutalk.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

@OptIn(UnstableApi::class)
class SidesProcessor : BaseAudioProcessor() {
    @Volatile var mix = false
    @Volatile var gainLeft = 1f
    @Volatile var gainRight = 1f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount == 2) inputAudioFormat
        else AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        process(inputBuffer, out, mix, gainLeft, gainRight)
        out.flip()
    }

    companion object {
        private const val MIX = 0.7071f

        fun shouldMix(stereo: Boolean, bothEars: Boolean): Boolean = stereo && bothEars

        fun process(input: ByteBuffer, out: ByteBuffer, mix: Boolean, gainLeft: Float, gainRight: Float) {
            if (!mix && gainLeft == 1f && gainRight == 1f) {
                out.put(input)
                return
            }
            while (input.remaining() >= 4) {
                val l = input.short * gainLeft
                val r = input.short * gainRight
                if (mix) {
                    val m = clamp((l + r) * MIX)
                    out.putShort(m)
                    out.putShort(m)
                } else {
                    out.putShort(clamp(l))
                    out.putShort(clamp(r))
                }
            }
            input.position(input.limit())
        }

        private fun clamp(v: Float): Short = v.coerceIn(-32768f, 32767f).toInt().toShort()
    }
}
