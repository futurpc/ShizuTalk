package app.shizutalk

import android.app.Application
import android.content.res.Configuration
import app.shizutalk.access.Access
import app.shizutalk.calls.CallApps
import app.shizutalk.data.CallRecord
import app.shizutalk.data.CallStore
import app.shizutalk.drive.DriveSync
import app.shizutalk.search.AiSearch
import app.shizutalk.server.ServerSync
import app.shizutalk.transcription.Speech
import app.shizutalk.update.UpdateNotice
import app.shizutalk.widget.WidgetRefresh
import app.shizutalk.work.Notifications
import app.shizutalk.work.ShizukuWatch
import kotlin.concurrent.thread

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        CallRecord.unknownTitle = getString(R.string.unknown_number)
        CallRecord.appCallTitle = getString(R.string.app_call_title)
        CallRecord.appNames = { CallApps.name(this, it) }
        CallStore.init(this)
        DriveSync.install(this)
        AiSearch.install(this)
        ServerSync.install(this)
        Notifications.createChannels(this)
        UpdateNotice.createChannel(this)
        UpdateNotice.schedule(this)
        Access.install(this)
        ShizukuWatch.install(this)
        WidgetRefresh.install(this)
        thread(name = "old-speech-models") { Speech.dropOldModels(this) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        CallRecord.unknownTitle = getString(R.string.unknown_number)
        CallRecord.appCallTitle = getString(R.string.app_call_title)
        Notifications.createChannels(this)
        UpdateNotice.createChannel(this)
        WidgetRefresh.request()
    }
}
