package app.shizutalk.transcription

import android.content.Context
import android.content.Intent
import app.shizutalk.shell.AudioWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.sin

object DebugDecode {
    private fun decode(file: File, channel: Int): String = try {
        var samples = 0L
        var sum = 0.0
        val f = AudioStream.decode(file, channel) { y, n ->
            for (i in 0 until n) sum += y[i] * y[i]
            samples += n
        }
        "ok samples=$samples ms=${samples * 1000 / AudioStream.RATE} energy=${"%.4f".format(sum)} in=${f[0]}Hz/${f[1]}ch"
    } catch (t: Throwable) {
        "FAIL ${t.javaClass.simpleName} cause=${t.cause?.javaClass?.name} oldText=\"${IOException(t.cause ?: t).message}\""
    }

    private fun write(out: File, seconds: Int, channels: Int, slowMs: Long) {
        RandomAccessFile(out, "rw").use { raf ->
            raf.setLength(0)
            val w = AudioWriter(raf.fd, 48_000, channels)
            val frame = 960
            val pcm = ShortArray(frame * channels)
            var t = 0L
            repeat(seconds * 50) { i ->
                for (k in 0 until frame) {
                    val v = (sin(2 * PI * 300 * (t + k) / 48_000.0) * 8000 * ((i / 25) % 2)).toInt().toShort()
                    for (c in 0 until channels) pcm[k * channels + c] = if (c == 0) v else (v / 2).toShort()
                }
                t += frame
                w.write(pcm, frame)
                if (slowMs > 0 && i % 50 == 49) Thread.sleep(slowMs)
            }
            w.finish()
        }
    }

    private fun inject(passes: Int, at: Long) {
        val left = AtomicInteger(passes)
        AudioStream.fault = if (passes <= 0) null else AudioStream.Fault { _, packet -> packet == at && left.getAndDecrement() > 0 }
    }

    suspend fun handle(context: Context, intent: Intent): String {
        if (intent.hasExtra("failPasses")) inject(intent.getIntExtra("failPasses", 0), intent.getLongExtra("atPacket", 200L))
        val dir = File(context.filesDir, "debug").apply { mkdirs() }
        val name = intent.getStringExtra("file") ?: "speech.ogg"
        val file = File(dir, name)
        val channel = intent.getIntExtra("channel", 0)
        return when (intent.getStringExtra("do")) {
            "write" -> {
                write(file, intent.getIntExtra("seconds", 90), intent.getIntExtra("channels", 2), 0)
                "wrote ${file.length()} bytes"
            }
            "decode" -> decode(file, channel)
            "tail" -> {
                val bytes = file.readBytes()
                val last = String(bytes, Charsets.ISO_8859_1).lastIndexOf("OggS")
                "size=${bytes.size} lastPage=$last headerType=${if (last >= 0) bytes[last + 5].toInt() and 0xff else -1}"
            }
            "cuts" -> {
                val bytes = file.readBytes()
                val step = intent.getIntExtra("step", 997)
                val from = intent.getIntExtra("from", bytes.size - 20_000).coerceAtLeast(1)
                val tmp = File(dir, "cut.ogg")
                val out = StringBuilder()
                var cut = from
                while (cut < bytes.size) {
                    tmp.writeBytes(bytes.copyOf(cut))
                    out.append("cut=$cut ").append(decode(tmp, channel)).append('\n')
                    cut += step
                }
                out.toString()
            }
            "growing" -> coroutineScope {
                val growing = File(dir, "growing.ogg")
                val writer = launch(Dispatchers.IO) { write(growing, intent.getIntExtra("seconds", 90), 2, intent.getLongExtra("slow", 100)) }
                val results = StringBuilder()
                while (writer.isActive) {
                    if (growing.length() > 4096) results.append("at=${growing.length()} ").append(decode(growing, channel)).append('\n')
                }
                results.append("final=${growing.length()} ").append(decode(growing, channel))
                results.toString()
            }
            "parallel" -> coroutineScope {
                val n = intent.getIntExtra("n", 8)
                (0 until n).map { i -> async(Dispatchers.IO) { "#$i ${decode(file, i % 2)}" } }.awaitAll().joinToString("\n")
            }
            else -> "unknown"
        }
    }
}
