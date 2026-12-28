package app.shizutalk.work

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object Jobs {
    data class Progress(val label: String, val fraction: Float?)

    private val _running = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val running: StateFlow<Map<String, Progress>> = _running

    fun set(key: String, label: String, fraction: Float?) {
        _running.value = _running.value + (key to Progress(label, fraction))
    }

    fun clear(key: String) {
        _running.value = _running.value - key
    }
}
