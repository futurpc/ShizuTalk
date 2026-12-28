package app.shizutalk.calls

import java.text.Collator

object CallAppDump {
    data class Requester(
        val mode: String?,
        val uid: Int?,
        val packageName: String?,
        val behalfUid: Int? = null,
        val behalfPackage: String? = null,
    )

    data class Audio(val mode: String?, val requesters: List<Requester>)

    data class TelecomCall(val id: String, val state: String, val packageName: String, val user: Int = 0)

    data class Telecom(val calls: List<TelecomCall>)

    private val MODES = listOf(
        "MODE_NORMAL", "MODE_RINGTONE", "MODE_IN_CALL", "MODE_IN_COMMUNICATION",
        "MODE_CALL_SCREENING", "MODE_CALL_REDIRECT", "MODE_COMMUNICATION_REDIRECT",
    )
    private val MODE_NAME = Regex("MODE_[A-Z_]+")
    private val FIELD = Regex("^(Mode|Uid|Pid|Package)\\s*[:=]\\s*(\\S+)", RegexOption.IGNORE_CASE)
    private val INLINE_UID = Regex("\\b(?:m?uid)\\s*[:= ]\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val INLINE_MODE = Regex("\\bmMode\\s*=\\s*([A-Z_]+|\\d+)")
    private val PACKAGE = Regex("\\b([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)\\b")
    private val BEHALF = Regex("on\\s*behalf\\s*of", RegexOption.IGNORE_CASE)
    private val SIDE_UID = Regex("\\buid\\s*[:= ]\\s*(-?\\d+)", RegexOption.IGNORE_CASE)
    private val SIDE_PACKAGE = Regex("\\b(?:pkg|package)\\s*[:= ]\\s*([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)", RegexOption.IGNORE_CASE)
    private val REQUESTED_MODE = Regex("\\breqMode\\s*=\\s*(MODE_[A-Z_]+|\\d+)")
    private val STAMP = Regex("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}")
    private val EVENT = Regex("\\]\\s*[a-zA-Z]+\\s*:\\s*actual\\s*=")
    private val CALL_ID = Regex("Call id=([^,\\s\\]]+)")
    private val CALL_STATE = Regex("\\bstate=([A-Z_]+)")
    private val CALL_APP = Regex("\\btpac=ComponentInfo\\{([^/}]+)/[^}]*\\}(?:.*?\\bUserHandle\\{(\\d+)\\})?")

    fun modeName(raw: String?): String? {
        val value = raw?.trim()?.trimEnd(',') ?: return null
        value.toIntOrNull()?.let { return MODES.getOrNull(it) }
        return MODE_NAME.find(value)?.value
    }

    fun audio(text: String): Audio {
        var actual: String? = null
        var requested: String? = null
        val groups = mutableListOf<MutableMap<String, String>>()
        val sessions = mutableListOf<Requester>()
        var current: MutableMap<String, String>? = null
        var inSessions = false
        var fallback: Requester? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim().trimStart('#').trim().removePrefix("-").trim()
            if (line.isEmpty()) {
                inSessions = false
                current = null
                continue
            }
            if (STAMP.containsMatchIn(line)) continue
            if (line.startsWith("AudioModeSessions", ignoreCase = true)) {
                inSessions = true
                current = null
                continue
            }
            if (inSessions && (line.startsWith("mAudioModeOwner") || line.startsWith("Mode owner", ignoreCase = true) || line.contains("mode =", ignoreCase = true))) {
                inSessions = false
            }
            if (inSessions) {
                if (line.equals("None", ignoreCase = true)) continue
                if (line.contains("event", ignoreCase = true)) {
                    inSessions = false
                    continue
                }
                if (EVENT.containsMatchIn(line)) continue
                if (line.contains("uid", ignoreCase = true) || BEHALF.containsMatchIn(line)) {
                    session(line)?.let(sessions::add)
                    continue
                }
                inSessions = false
            }
            when {
                line.startsWith("Actual mode", ignoreCase = true) -> actual = modeName(line.substringAfter('='))
                line.startsWith("Requested mode", ignoreCase = true) -> requested = modeName(line.substringAfter('='))
                line.startsWith("Mode owner stack", ignoreCase = true) -> current = null
                line.startsWith("Mode owner:", ignoreCase = true) -> {
                    current = mutableMapOf<String, String>().also { groups.add(it) }
                    fill(line.substringAfter(':'), current, always = true)
                }
                line.startsWith("Requester #", ignoreCase = true) -> current = mutableMapOf<String, String>().also { groups.add(it) }
                line.startsWith("mAudioModeOwner") -> {
                    val uid = INLINE_UID.find(line)?.groupValues?.get(1)?.toIntOrNull()
                    val mode = modeName(INLINE_MODE.find(line)?.groupValues?.get(1))
                    if (uid != null && uid > 0) fallback = Requester(mode, uid, null)
                    if (actual == null && requested == null && mode != null) requested = mode
                }
                current != null -> fill(line, current, always = false)
            }
        }
        val requesters = groups.mapNotNull { g ->
            val uid = g["uid"]?.toIntOrNull()
            val pkg = g["package"]?.takeIf { PACKAGE.matches(it) }
            val behalfUid = g["behalfuid"]?.toIntOrNull()?.takeIf { it >= 0 }
            val behalfPackage = g["behalfpackage"]
            if (uid == null && pkg == null && behalfUid == null && behalfPackage == null) null
            else Requester(modeName(g["mode"]), uid, pkg, behalfUid, behalfPackage)
        } + sessions + listOfNotNull(fallback)
        val mode = actual ?: requested ?: requesters.firstOrNull()?.mode
        return Audio(mode, requesters)
    }

    private fun fill(text: String, into: MutableMap<String, String>, always: Boolean) {
        val at = BEHALF.find(text)
        val own = if (at == null) text else text.substring(0, at.range.first)
        FIELD.find(own.trim())?.let { m -> into.putIfAbsent(m.groupValues[1].lowercase(), m.groupValues[2]) }
        if (always || own.contains('=')) {
            val found = mutableMapOf<String, String>()
            inline(own, found)
            found.forEach { (k, v) -> into.putIfAbsent(k, v) }
        }
        if (at != null) {
            val other = text.substring(at.range.last + 1)
            SIDE_UID.find(other)?.let { into.putIfAbsent("behalfuid", it.groupValues[1]) }
            SIDE_PACKAGE.find(other)?.let { into.putIfAbsent("behalfpackage", it.groupValues[1]) }
        }
    }

    private fun session(line: String): Requester? {
        val at = BEHALF.find(line)
        val own = if (at == null) line else line.substring(0, at.range.first)
        val other = at?.let { line.substring(it.range.last + 1) }
        val uid = SIDE_UID.find(own)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it >= 0 }
        val pkg = SIDE_PACKAGE.find(own)?.groupValues?.get(1)
        val behalfUid = other?.let { SIDE_UID.find(it) }?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it >= 0 }
        val behalfPackage = other?.let { SIDE_PACKAGE.find(it) }?.groupValues?.get(1)
        if (uid == null && pkg == null && behalfUid == null && behalfPackage == null) return null
        val mode = modeName(REQUESTED_MODE.find(line)?.groupValues?.get(1)) ?: MODE_NAME.find(line)?.value
        return Requester(mode, uid, pkg, behalfUid, behalfPackage)
    }

    private fun inline(rest: String, into: MutableMap<String, String>) {
        if (rest.isBlank()) return
        INLINE_UID.find(rest)?.let { into["uid"] = it.groupValues[1] }
        MODE_NAME.find(rest)?.let { into["mode"] = it.value }
        PACKAGE.findAll(rest).map { it.value }.firstOrNull { !it.startsWith("android.os.") }?.let { into["package"] = it }
    }

    fun telecom(text: String): Telecom {
        val calls = LinkedHashMap<String, TelecomCall>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            val id = CALL_ID.find(line)?.groupValues?.get(1) ?: continue
            val state = CALL_STATE.find(line)?.groupValues?.get(1) ?: continue
            val app = CALL_APP.find(line)?.groupValues ?: continue
            calls.putIfAbsent(id, TelecomCall(id, state, app[1], app[2].toIntOrNull() ?: 0))
        }
        return Telecom(calls.values.toList())
    }
}

object CallAppRules {
    sealed interface Verdict {
        data class App(val packageName: String, val user: Int = 0) : Verdict

        data object Cellular : Verdict

        data object Unknown : Verdict
    }

    const val PER_USER_RANGE = 100_000
    private const val FIRST_APP_UID = 10_000

    private val COMMUNICATION = setOf("MODE_IN_COMMUNICATION", "MODE_COMMUNICATION_REDIRECT")
    private val CELLULAR = setOf("MODE_IN_CALL", "MODE_CALL_SCREENING", "MODE_CALL_REDIRECT")
    private val LIVE = setOf("ACTIVE", "DIALING", "CONNECTING", "PULLING", "ANSWERED", "AUDIO_PROCESSING")
    private val SYSTEM = setOf(
        "android", "com.android.phone", "com.android.server.telecom", "com.android.systemui", "com.android.shell",
        "com.android.bluetooth", "com.google.android.bluetooth", "com.android.dialer", "com.google.android.dialer",
        "com.android.incallui", "com.samsung.android.dialer", "com.samsung.android.incallui",
    )

    fun userOf(uid: Int): Int = uid / PER_USER_RANGE

    fun isAppUid(uid: Int): Boolean = uid % PER_USER_RANGE >= FIRST_APP_UID

    fun isSystem(packageName: String, own: String): Boolean =
        packageName.isBlank() || packageName == own || packageName.startsWith("app.shizutalk") ||
            packageName in SYSTEM || packageName.contains("telephony") || packageName.split('.').any { it == "ims" || it == "imsservice" }

    fun decide(
        audio: CallAppDump.Audio,
        telecom: CallAppDump.Telecom,
        ignored: (String) -> Boolean,
        packagesFor: (Int) -> List<String>,
    ): Verdict {
        val live = telecom.calls.filter { it.state in LIVE }
        if (live.any { ignored(it.packageName) }) return Verdict.Cellular
        if (audio.mode in CELLULAR) return Verdict.Cellular
        live.sortedBy { it.state != "ACTIVE" }.firstOrNull()?.let { return Verdict.App(it.packageName, it.user) }
        if (audio.mode !in COMMUNICATION) return Verdict.Unknown
        fun pick(packageName: String?, uid: Int?): String? =
            (packageName?.let(::listOf) ?: uid?.let(packagesFor).orEmpty()).firstOrNull { !ignored(it) }
        for (r in audio.requesters) {
            if (r.mode != null && r.mode !in COMMUNICATION) continue
            if (r.uid == null || isAppUid(r.uid)) pick(r.packageName, r.uid)?.let { return Verdict.App(it, userOf(r.uid ?: 0)) }
            if (r.behalfUid == null || isAppUid(r.behalfUid)) pick(r.behalfPackage, r.behalfUid)?.let { return Verdict.App(it, userOf(r.behalfUid ?: 0)) }
        }
        return Verdict.Unknown
    }

    fun choices(
        known: Iterable<String>,
        services: Iterable<String>,
        installed: (String) -> Boolean,
        ignored: (String) -> Boolean,
        name: (String) -> String,
    ): List<String> {
        val collator = Collator.getInstance()
        return (known.filter(installed) + services)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !ignored(it) }
            .distinct()
            .sortedWith(compareBy(collator) { name(it) })
    }

    data class Logged(val number: String?, val component: String?, val date: Long, val durationSec: Long) {
        fun endedBefore(start: Long): Boolean = date > 0 && date + durationSec * 1000 <= start
    }

    data class Outcome(val appPackage: String?, val logIsThisCall: Boolean)

    fun afterCall(detected: String?, startedWithNumber: Boolean, logged: Logged?, recordingStart: Long, ignored: (String) -> Boolean): Outcome {
        if (startedWithNumber) return Outcome(null, true)
        val app = detected?.takeUnless(ignored)
        if (logged == null) return Outcome(app, true)
        if (app != null && logged.endedBefore(recordingStart)) return Outcome(app, false)
        if (!logged.number.isNullOrBlank()) return Outcome(null, true)
        val loggedPackage = logged.component?.substringBefore('/')?.trim()
        return Outcome(if (loggedPackage.isNullOrEmpty() || ignored(loggedPackage)) null else loggedPackage, true)
    }
}

object CallAppNames {
    private val KNOWN = mapOf(
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram",
        "org.thunderdog.challegram" to "Telegram X",
        "com.google.android.apps.tachyon" to "Google Meet",
        "com.google.android.apps.meetings" to "Google Meet",
        "com.google.android.apps.dynamite" to "Google Chat",
        "com.google.android.apps.googlevoice" to "Google Voice",
        "com.google.android.gm" to "Gmail",
        "org.thoughtcrime.securesms" to "Signal",
        "com.viber.voip" to "Viber",
        "us.zoom.videomeetings" to "Zoom",
        "com.microsoft.teams" to "Teams",
        "com.skype.raider" to "Skype",
        "com.Slack" to "Slack",
        "com.discord" to "Discord",
        "com.facebook.orca" to "Messenger",
        "com.facebook.katana" to "Facebook",
        "com.instagram.android" to "Instagram",
        "com.snapchat.android" to "Snapchat",
        "jp.naver.line.android" to "LINE",
        "com.tencent.mm" to "WeChat",
        "com.kakao.talk" to "KakaoTalk",
        "im.thebot.messenger" to "BOTIM",
        "ch.threema.app" to "Threema",
        "com.wire" to "Wire",
        "im.vector.app" to "Element",
    )

    fun known(packageName: String): String? = KNOWN[packageName]

    fun knownPackages(): Set<String> = KNOWN.keys

    fun fallback(packageName: String): String {
        known(packageName)?.let { return it }
        val parts = packageName.split('.').filter { it.isNotBlank() }
        val generic = setOf("android", "app", "apps", "mobile", "client", "messenger", "voip", "free", "pro", "lite")
        val word = parts.lastOrNull { it.lowercase() !in generic } ?: parts.lastOrNull() ?: packageName
        return word.replaceFirstChar { it.titlecase() }
    }
}
