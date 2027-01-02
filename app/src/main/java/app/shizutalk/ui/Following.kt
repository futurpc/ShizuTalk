package app.shizutalk.ui

class Following {
    var on = false
        private set
    private var away = true

    fun seen(visible: Boolean) {
        if (on) return
        if (!visible) away = true else if (away) start()
    }

    fun start() {
        on = true
        away = false
    }

    fun stop() {
        on = false
    }

    fun lose() {
        on = false
        away = true
    }
}
