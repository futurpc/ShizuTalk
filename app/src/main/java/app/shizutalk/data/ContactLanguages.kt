package app.shizutalk.data

import android.content.Context
import android.content.SharedPreferences
import android.telephony.PhoneNumberUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

@Serializable
data class ContactLanguage(val number: String, val name: String? = null, val packId: String)

class ContactLanguages internal constructor(private val prefs: SharedPreferences, private val same: (String, String) -> Boolean) {
    companion object {
        private const val KEY = "contacts"
        private val serializer = ListSerializer(ContactLanguage.serializer())
        @Volatile private var instance: ContactLanguages? = null

        @Suppress("DEPRECATION")
        fun get(context: Context): ContactLanguages = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                ContactLanguages(app.getSharedPreferences("contact_languages", Context.MODE_PRIVATE)) { a, b -> PhoneNumberUtils.compare(app, a, b) }
            }.also { instance = it }
        }
    }

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    val entries: List<ContactLanguage>
        get() = prefs.getString(KEY, null)?.let { runCatching { CallStore.json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    fun of(number: String?): String? {
        val n = number?.takeIf { it.isNotBlank() } ?: return null
        return entries.firstOrNull { same(it.number, n) }?.packId
    }

    @Synchronized
    fun set(number: String, name: String?, packId: String) =
        write(entries.filterNot { same(it.number, number) } + ContactLanguage(number, name, packId))

    @Synchronized
    fun remove(number: String) = write(entries.filterNot { same(it.number, number) })

    private fun write(items: List<ContactLanguage>) {
        prefs.edit().putString(KEY, CallStore.json.encodeToString(serializer, items)).apply()
        _version.value++
    }
}
