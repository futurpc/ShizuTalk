package app.shizutalk.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import app.shizutalk.data.CallStore
import app.shizutalk.data.Settings
import app.shizutalk.security.AppLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object WidgetRefresh {
    private const val TAG = "ShizuTalkWidget"
    private const val SETTLE_MS = 400L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val turn = Mutex()
    private val requests = MutableStateFlow(0)
    private val _state = MutableStateFlow<WidgetState?>(null)
    val state: StateFlow<WidgetState?> = _state

    fun install(context: Context) {
        val app = context.applicationContext
        scope.launch { AppLock.get(app).version.collectLatest { refreshSafely(app) } }
        scope.launch {
            val settings = Settings.get(app)
            val looks = settings.version.map { settings.themeMode to settings.dynamicColor }.distinctUntilChanged()
            merge(CallStore.calls, looks, requests).conflate().collect {
                delay(SETTLE_MS)
                refreshSafely(app)
            }
        }
    }

    suspend fun refreshSafely(context: Context) {
        try {
            refresh(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the widget was not refreshed", e)
        }
    }

    fun request() {
        requests.value++
    }

    fun placed(context: Context): Boolean = runCatching {
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, CallsWidgetReceiver::class.java)).isNotEmpty()
    }.getOrDefault(false)

    suspend fun load(context: Context): WidgetState = turn.withLock {
        WidgetState.now(context).also { _state.value = it }
    }

    private suspend fun refresh(context: Context) {
        if (!placed(context)) return
        val changed = turn.withLock {
            val next = WidgetState.now(context)
            val before = _state.value
            _state.value = next
            next != before
        }
        WidgetClock.start(context)
        if (changed) CallsWidget().updateAll(context)
    }
}
