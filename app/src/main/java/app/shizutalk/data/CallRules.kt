package app.shizutalk.data

import android.content.Context
import android.content.SharedPreferences
import android.telephony.PhoneNumberUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class RuleEntry(val number: String, val name: String?)

data class AppKey(val packageName: String, val work: Boolean = false) {
    override fun toString(): String = if (work) packageName + WORK else packageName

    companion object {
        private const val WORK = "@work"

        fun parse(text: String): AppKey = AppKey(text.removeSuffix(WORK), text.endsWith(WORK))

        fun split(off: Set<String>): Set<String> = off.flatMap { listOf(it, AppKey(parse(it).packageName, true).toString()) }.toSet()
    }
}

enum class RuleList { ALWAYS, NEVER }

enum class RuleDecision { RECORD, OFFER, SKIP }

object RecordRules {
    fun decide(
        auto: AutoRecord,
        direction: Direction,
        number: String?,
        inContacts: Boolean?,
        always: List<String>,
        never: List<String>,
        same: (String, String) -> Boolean,
        hidden: Boolean = false,
        app: AppKey? = null,
        offApps: Set<String> = emptySet(),
    ): RuleDecision {
        val n = number?.takeIf { it.isNotBlank() }
        if (appOff(n, app, offApps)) return RuleDecision.SKIP
        if (n != null && never.any { same(it, n) }) return RuleDecision.SKIP
        if (n != null && always.any { same(it, n) }) return RuleDecision.RECORD
        val caller = AutoRecord.classify(number, inContacts, hidden)
        return if (auto.records(caller, direction)) RuleDecision.RECORD else RuleDecision.OFFER
    }

    fun appOff(number: String?, app: AppKey?, offApps: Set<String>): Boolean =
        number.isNullOrBlank() && app != null && app.toString() in offApps

    fun appCall(number: String?, managed: Boolean?): Boolean = number.isNullOrBlank() && managed != true

    fun anyAppOff(offApps: Set<String>, installed: (AppKey) -> Boolean): Boolean = offApps.any { installed(AppKey.parse(it)) }
}

class CallRules internal constructor(private val context: Context, private val prefs: SharedPreferences) {
    companion object {
        @Volatile private var instance: CallRules? = null
        fun get(context: Context): CallRules = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { CallRules(it, it.getSharedPreferences("rules", Context.MODE_PRIVATE)) }.also { instance = it }
        }
    }

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    fun entries(list: RuleList): List<RuleEntry> {
        val json = runCatching { JSONArray(prefs.getString(list.name, "[]")) }.getOrElse { JSONArray() }
        return (0 until json.length()).mapNotNull { i ->
            json.optJSONObject(i)?.let { o -> o.optString("number").takeIf { it.isNotBlank() }?.let { RuleEntry(it, o.optString("name").ifBlank { null }) } }
        }
    }

    val hasEntries: Boolean get() = entries(RuleList.ALWAYS).isNotEmpty() || entries(RuleList.NEVER).isNotEmpty()

    fun add(list: RuleList, entry: RuleEntry) {
        RuleList.entries.forEach { l -> write(l, entries(l).filterNot { same(it.number, entry.number) }) }
        write(list, entries(list) + entry)
    }

    fun remove(list: RuleList, number: String) = write(list, entries(list).filterNot { it.number == number })

    fun decide(auto: AutoRecord, direction: Direction, number: String?, inContacts: Boolean?, hidden: Boolean = false, app: AppKey? = null): RuleDecision = RecordRules.decide(
        auto, direction, number, inContacts,
        entries(RuleList.ALWAYS).map { it.number }, entries(RuleList.NEVER).map { it.number }, ::same, hidden, app, offApps,
    )

    val offApps: Set<String>
        get() {
            val saved = prefs.getStringSet("offApps", null)?.toSet().orEmpty()
            return if (prefs.getBoolean("offAppsSplit", false)) saved else AppKey.split(saved)
        }

    fun recordsApp(app: AppKey): Boolean = app.toString() !in offApps

    fun anyAppOff(installed: (AppKey) -> Boolean): Boolean = RecordRules.anyAppOff(offApps, installed)

    fun setApp(app: AppKey, on: Boolean, everywhere: Boolean = false) {
        val keys = if (everywhere) AppKey.split(setOf(app.packageName)) else setOf(app.toString())
        val next = if (on) offApps - keys else offApps + keys
        prefs.edit().putStringSet("offApps", next).putBoolean("offAppsSplit", true).apply()
        _version.value++
    }

    fun listOf(number: String?): RuleList? {
        val n = number?.takeIf { it.isNotBlank() } ?: return null
        return when {
            entries(RuleList.NEVER).any { same(it.number, n) } -> RuleList.NEVER
            entries(RuleList.ALWAYS).any { same(it.number, n) } -> RuleList.ALWAYS
            else -> null
        }
    }

    var vibrate: Boolean
        get() = prefs.getBoolean("vibrate", false)
        set(v) { prefs.edit().putBoolean("vibrate", v).apply(); _version.value++ }

    fun resetVibrate() { prefs.edit().remove("vibrate").apply(); _version.value++ }

    var floatingButton: Boolean
        get() = prefs.getBoolean("floatingButton", false)
        set(v) { prefs.edit().putBoolean("floatingButton", v).apply(); _version.value++ }

    var floatingRight: Boolean
        get() = prefs.getBoolean("floatingRight", true)
        set(v) { prefs.edit().putBoolean("floatingRight", v).apply() }

    var floatingY: Float
        get() = prefs.getFloat("floatingY", 0.38f)
        set(v) { prefs.edit().putFloat("floatingY", v.coerceIn(0f, 1f)).apply() }

    @Suppress("DEPRECATION")
    private fun same(a: String, b: String): Boolean = PhoneNumberUtils.compare(context, a, b)

    private fun write(list: RuleList, items: List<RuleEntry>) {
        val json = JSONArray()
        items.forEach { e -> json.put(JSONObject().put("number", e.number).apply { e.name?.let { put("name", it) } }) }
        prefs.edit().putString(list.name, json.toString()).apply()
        _version.value++
    }
}
