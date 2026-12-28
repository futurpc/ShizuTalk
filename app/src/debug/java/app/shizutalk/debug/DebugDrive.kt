package app.shizutalk.debug

import android.content.Context
import android.content.Intent
import app.shizutalk.data.CallStore
import app.shizutalk.data.Recordings
import app.shizutalk.data.Retention
import app.shizutalk.data.Settings
import app.shizutalk.drive.DriveError
import app.shizutalk.drive.DriveFetch
import app.shizutalk.drive.DrivePrefs
import app.shizutalk.drive.DriveSync
import app.shizutalk.work.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object DebugDrive {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var local: LocalDrive? = null

    private fun drive(context: Context): LocalDrive = local ?: LocalDrive(context).also { local = it }

    suspend fun handle(context: Context, intent: Intent): String {
        val prefs = DrivePrefs.get(context)
        val out = when (intent.getStringExtra("do")) {
            "fake" -> {
                val d = drive(context)
                d.delayPerChunkMs = intent.getLongExtra("delay", 0L)
                DriveSync.testClient = d
                if (!prefs.connected) {
                    prefs.account = d.user()
                    prefs.refsAccount = d.user()
                    prefs.connected = true
                    prefs.enabled = true
                }
                "fake drive on"
            }
            "unfake" -> {
                DriveSync.testClient = null
                "fake drive off"
            }
            "set" -> {
                intent.getStringExtra("wifi")?.let { prefs.wifiOnly = it.toBoolean() }
                intent.getStringExtra("charging")?.let { prefs.chargingOnly = it.toBoolean() }
                intent.getStringExtra("pinned")?.let { prefs.pinnedOnly = it.toBoolean() }
                intent.getStringExtra("keep")?.let { prefs.keepOnPhone = it.toBoolean() }
                intent.getStringExtra("enabled")?.let { prefs.enabled = it.toBoolean() }
                intent.getStringExtra("autoDelete")?.let { Settings.get(context).autoDeleteDays = it.toInt() }
                intent.getStringExtra("keepText")?.let { Settings.get(context).autoDeleteKeepText = it.toBoolean() }
                DriveSync.settingsChanged(context)
                "set"
            }
            "now" -> {
                DriveSync.backUpNow(context)
                "scheduled"
            }
            "run" -> {
                scope.launch { DriveSync.runJob(context) { false } }
                "started"
            }
            "fail" -> {
                drive(context).failNext = DriveError.Kind.valueOf(intent.getStringExtra("kind") ?: "TRANSIENT")
                "next call fails"
            }
            "reconnect" -> {
                prefs.needsReconnect = true
                Notifications.driveReconnect(context)
                "reconnect shown"
            }
            "full" -> {
                Notifications.driveFull(context)
                "full shown"
            }
            "restore" -> {
                val d = drive(context)
                val items = DriveSync.scan(context, d)
                DriveSync.restore(context, DriveSync.Offer(items, d))
                "restoring ${items.size}"
            }
            "fetch" -> {
                val call = CallStore.get(intent.getStringExtra("id")!!)!!
                DriveFetch.start(context, call, intent.getBooleanExtra("phone", false))
                "fetching ${call.id}"
            }
            "sweep" -> {
                Retention.sweep(context)
                "swept"
            }
            "texts" -> drive(context).texts()
            "dropRemote" -> {
                drive(context).remove(intent.getStringExtra("id")!!)
                "dropped"
            }
            "disconnect" -> {
                prefs.disconnect()
                DriveSync.testClient = null
                "disconnected"
            }
            else -> ""
        }
        val calls = (CallStore.calls.value + CallStore.bin.value).joinToString("\n") { c ->
            "${c.id} deleted=${c.audioDeleted} bin=${c.deletedAt != null} pinned=${c.pinned} size=${Recordings.size(context, c)} drive=${c.drive}"
        }
        return "$out\nconnected=${prefs.connected} account=${prefs.account} enabled=${prefs.enabled} wifi=${prefs.wifiOnly} charging=${prefs.chargingOnly} " +
            "pinned=${prefs.pinnedOnly} keep=${prefs.keepOnPhone} folder=${prefs.folderId} last=${prefs.lastBackup} error=${prefs.lastError} " +
            "reconnect=${prefs.needsReconnect} status=${DriveSync.status.value} restore=${DriveSync.restore.value} waiting=${DriveSync.waiting(context)}\n" +
            "$calls\nREMOTE\n${local?.describe() ?: LocalDrive(context).describe()}"
    }
}
