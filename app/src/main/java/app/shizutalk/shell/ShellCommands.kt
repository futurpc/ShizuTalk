package app.shizutalk.shell

import app.shizutalk.BuildConfig

object CallState {
    const val AUDIO = "dumpsys -t 2 audio | " +
        "sed -n -e '/^Audio mode:/,/^\$/{p;d;}' -e '/^## Audio mode:/,/^\$/{p;d;}' -e '/^ *AudioModeSessions:/,/^\$/{p;d;}' -e '/mAudioModeOwner/p' | " +
        "grep -v -E '^ *[0-9]{2}-[0-9]{2} [0-9]{2}:' | head -c 3800"
    const val TELECOM = "dumpsys -t 2 telecom | grep -F '[Call id=' | head -c 3800"
}

object CallNotice {
    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    fun isPackage(name: String?): Boolean = name != null && PACKAGE.matches(name)

    fun command(packageName: String?): String? {
        if (!isPackage(packageName)) return null
        return "dumpsys -t 2 notification --noredact | " +
            "awk 'function out(){if(on&&call)printf \"NotificationRecord(\\n%s\",kept; on=0} " +
            "/^ *NotificationRecord\\(/{out(); on=index(\$0,\"pkg=$packageName \")>0; call=index(\$0,\"category=call\")>0; kept=\"\"} " +
            "on && /CallStyle\\)/{call=1} on && /^ *android\\.(title|text|template|callType)=/{kept=kept \$0 \"\\n\"} END{out()}' | head -c 3000"
    }
}

object OwnRights {
    const val PER_USER_RANGE = 100_000

    fun floatingButton(user: Int): String = "appops set --user $user ${BuildConfig.APPLICATION_ID} SYSTEM_ALERT_WINDOW allow"

    fun secureSettings(user: Int): String = "pm grant --user $user ${BuildConfig.APPLICATION_ID} android.permission.WRITE_SECURE_SETTINGS"
}

internal object ShellCommands {
    private const val MAX_OUTPUT = 4000

    fun run(command: String, input: String = ""): String? = try {
        val process = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        process.outputStream.use { it.write(input.toByteArray()) }
        val output = process.inputStream.bufferedReader().readText()
        output.take(MAX_OUTPUT).takeIf { process.waitFor() == 0 }
    } catch (e: Exception) {
        null
    }
}
