package app.shizutalk.server

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.data.Copies
import app.shizutalk.data.JobState
import app.shizutalk.drive.CallText
import app.shizutalk.drive.Sidecar
import app.shizutalk.drive.callTextWords
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object ServerSync {
    private const val TAG = "ShizuTalkServer"
    private const val JOB = 7701
    private const val SETTLE_MS = 15_000L
    private const val PATH = "/import/calls"

    private class Refused(val code: Int) : IOException("HTTP $code")

    fun install(context: Context) {
        val app = context.applicationContext
        val before = CallStore.onText
        CallStore.onText = { id ->
            before?.invoke(id)
            if (ServerPrefs.get(app).active) schedule(app)
        }
        if (ServerPrefs.get(app).active) schedule(app)
    }

    fun schedule(context: Context, delayMs: Long = SETTLE_MS) {
        val job = JobInfo.Builder(JOB, ComponentName(context, ServerJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(delayMs)
            .setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(true)
            .build()
        runCatching { context.getSystemService(JobScheduler::class.java).schedule(job) }
    }

    fun cancel(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(JOB)

    fun check(address: String, key: String): ServerProblem? = try {
        post(address, key, emptyList())
        null
    } catch (e: Refused) {
        problem(e.code)
    } catch (e: IOException) {
        ServerProblem.NETWORK
    }

    private fun problem(code: Int): ServerProblem = when {
        code == 401 || code == 403 -> ServerProblem.KEY
        ServerText.retry(code) -> ServerProblem.NETWORK
        else -> ServerProblem.REFUSED
    }

    fun run(context: Context, stop: () -> Boolean): Boolean = try {
        send(context, stop)
    } finally {
        ServerAlert.update(context)
    }

    private fun send(context: Context, stop: () -> Boolean): Boolean {
        val prefs = ServerPrefs.get(context)
        if (!prefs.active) return false
        val address = prefs.address ?: return false
        val key = prefs.key ?: run {
            prefs.problem = ServerProblem.KEY
            return false
        }
        val words = callTextWords(context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.US) }))
        val hashes = HashMap<String, String>()
        val files = CallStore.calls.value.filter(::ready).sortedBy { it.startedAt }.mapNotNull { call ->
            val transcript = CallStore.transcript(call.id)
            if (!CallText.wanted(call, transcript)) return@mapNotNull null
            val text = CallText.render(call, transcript, null, words).take(ServerText.MOST_TEXT)
            val hash = Sidecar.md5(text.encodeToByteArray())
            if (prefs.sentText(call.id) == hash) return@mapNotNull null
            hashes[call.id] = hash
            call.id to ServerFile("shizutalk:${call.id}", Copies.fileName(call).substringBeforeLast('.') + ".txt", text, CallStore.transcriptModified(call.id))
        }
        val ids = files.associate { (id, file) -> file.id to id }
        for (batch in ServerText.batches(files.map { it.second })) {
            if (stop() || !prefs.active) return true
            try {
                post(address, key, batch)
            } catch (e: Refused) {
                Log.w(TAG, "the server answered ${e.code}")
                prefs.problem = problem(e.code)
                return ServerText.retry(e.code)
            } catch (e: IOException) {
                Log.w(TAG, "could not reach the server: ${e.javaClass.simpleName}")
                prefs.problem = ServerProblem.NETWORK
                return true
            }
            if (prefs.address != address) return true
            prefs.markSent(batch.associate { file -> ids.getValue(file.id).let { it to hashes.getValue(it) } })
        }
        return false
    }

    private fun ready(call: CallRecord): Boolean =
        !call.inProgress && call.transcript != JobState.QUEUED && call.transcript != JobState.RUNNING && !(call.imported && call.importKey != null)

    private fun post(address: String, key: String, files: List<ServerFile>) {
        val body = Json.encodeToString(ServerFiles.serializer(), ServerFiles(files)).encodeToByteArray()
        val connection = (URL(address + PATH).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            doOutput = true
            setFixedLengthStreamingMode(body.size)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $key")
        }
        try {
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            if (code !in 200..299) throw Refused(code)
        } finally {
            connection.disconnect()
        }
    }
}
