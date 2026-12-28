package app.shizutalk.ui

object CallJump {
    private var pending: Pair<String, Long>? = null

    fun request(callId: String, startMs: Long) {
        pending = callId to startMs
    }

    fun take(callId: String): Long? {
        val p = pending ?: return null
        if (p.first != callId) return null
        pending = null
        return p.second
    }
}
