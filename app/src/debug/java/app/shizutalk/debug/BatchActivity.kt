package app.shizutalk.debug

import android.os.Bundle
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.shizutalk.summary.NanoLimitException
import app.shizutalk.summary.NanoLimits
import app.shizutalk.summary.Summarizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Date

class BatchActivity : ComponentActivity() {
    private var job: Job? = null
    private var done = 0
    private var total = 0
    private lateinit var view: TextView
    private val out by lazy { File(filesDir, "debug").apply { mkdirs() }.resolve("batch.txt") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = TextView(this).apply {
            setPadding(40, 120, 40, 40)
            textSize = 12f
        }
        setContentView(ScrollView(this).apply { addView(view) })
        val repeat = intent.getIntExtra("repeat", 3).coerceIn(1, 10)
        val gap = intent.getIntExtra("gapms", 3000).coerceIn(0, 120_000).toLong()
        job = lifecycleScope.launch { run(repeat, gap) }
    }

    override fun onStop() {
        super.onStop()
        if (job?.isActive == true) {
            job?.cancel()
            append("BATCH stopped: ShizuTalk left the screen after $done of $total.\n")
        }
    }

    private suspend fun run(repeat: Int, gap: Long) {
        val files = File(filesDir, "import").listFiles { f -> f.extension == "txt" }?.sortedBy { it.name }.orEmpty()
        total = files.size * repeat
        val started = System.currentTimeMillis()
        out.writeText("")
        append("BATCH start ${Date()} files=${files.size} repeat=$repeat gapms=$gap model=${Summarizer.modelName()} ${Summarizer.SETTINGS}\n\n")
        for (round in 1..repeat) {
            for (file in files) {
                if (done > 0 && gap > 0) delay(gap)
                val meta = TestTranscript.meta(file)
                val transcript = TestTranscript.read(file, meta.language)
                val t0 = System.currentTimeMillis()
                val result = try {
                    val s = Summarizer.summarize(transcript, meta.them)
                    val headline = if (s.headlinePending) "(waiting, Nano limit code ${s.limit?.code})" else s.headline
                    "took=${System.currentTimeMillis() - t0}ms\nheadline=$headline\n${s.text}"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NanoLimitException) {
                    "LIMIT code ${e.code}, retry after ${e.retryAfterMs ?: "unknown"} ms: ${e.message}"
                } catch (t: Throwable) {
                    "ERROR ${t.javaClass.simpleName}: ${t.message}"
                }
                done++
                append("=== ${file.nameWithoutExtension} run $round/$repeat (${meta.language}, ${meta.them})\n$result\n\n")
                if (result.startsWith("LIMIT code ${NanoLimits.BACKGROUND}") || result.contains("Background usage is blocked")) {
                    append("BATCH stopped: Gemini Nano refused because ShizuTalk was not on screen, after $done of $total.\n")
                    return
                }
            }
        }
        append("BATCH done $done/$total in ${(System.currentTimeMillis() - started) / 1000}s\n")
    }

    private fun append(text: String) {
        out.appendText(text)
        val shown = out.readText()
        if (::view.isInitialized) view.post { view.text = shown }
    }
}
