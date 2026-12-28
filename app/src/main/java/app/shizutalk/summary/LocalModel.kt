package app.shizutalk.summary

import android.content.Context
import app.shizutalk.R
import app.shizutalk.data.Settings
import app.shizutalk.work.ShownError
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

object LocalModel {
    private const val SPARE = 300_000_000L
    private val cancelled = ConcurrentHashMap.newKeySet<String>()

    fun cancelDownload(model: ModelFile) {
        cancelled += model.id
    }

    fun allowDownload(model: ModelFile) {
        cancelled -= model.id
    }

    fun downloadCancelled(model: ModelFile): Boolean = model.id in cancelled

    fun discardPart(context: Context, model: ModelFile) {
        File(dir(context, model), model.partName).delete()
    }

    private fun dir(context: Context, model: ModelFile) = File(context.filesDir, model.folder)

    fun file(context: Context, model: ModelFile) = File(dir(context, model), model.fileName)

    fun isInstalled(context: Context, model: ModelFile): Boolean = file(context, model).length() == model.bytes

    fun inUse(context: Context): SummaryModel? =
        SummaryModel.inUse(Settings.get(context).summaryModel, SummaryModel.entries.filter { isInstalled(context, it) }.toSet())

    fun required(context: Context): SummaryModel = inUse(context) ?: throw ShownError(R.string.error_no_summary_model)

    fun delete(context: Context, model: ModelFile) {
        file(context, model).delete()
        discardPart(context, model)
    }

    fun download(context: Context, model: ModelFile, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        if (isInstalled(context, model)) return
        if (cancelled()) throw IOException("Cancelled")
        val dir = dir(context, model).apply { mkdirs() }
        dir.listFiles()?.filter { model.isStray(it.name) }?.forEach { it.delete() }
        val part = File(dir, model.partName)
        if (part.length() > model.bytes) part.delete()
        if (dir.usableSpace < model.bytes - part.length() + SPARE) throw ShownError(R.string.error_no_space)
        if (part.length() < model.bytes) fetch(model, part, onProgress, cancelled)
        if (part.length() != model.bytes) throw ShownError(R.string.error_download_incomplete)
        if (sha256(part) != model.sha256) {
            part.delete()
            throw ShownError(R.string.error_download_damaged)
        }
        if (!part.renameTo(file(context, model))) throw ShownError(R.string.error_model_save)
    }

    private fun fetch(model: ModelFile, part: File, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean) {
        var done = part.length()
        val connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ShizuTalk-Android")
            if (done > 0) setRequestProperty("Range", "bytes=$done-")
        }
        try {
            val code = connection.responseCode
            if (code == 200) done = 0
            else if (code != 206) throw IOException("HTTP $code")
            connection.inputStream.use { input ->
                FileOutputStream(part, done > 0).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var last = 0L
                    while (true) {
                        if (cancelled()) throw IOException("Cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (done - last > 4_000_000) {
                            last = done
                            onProgress(done, model.bytes)
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(f: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
