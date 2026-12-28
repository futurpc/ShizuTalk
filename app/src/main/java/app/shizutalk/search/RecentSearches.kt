package app.shizutalk.search

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class RecentSearches internal constructor(private val prefs: SharedPreferences, private val max: Int = MAX) {
    companion object {
        const val MAX = 5
        private const val KEY = "recent"

        @Volatile private var instance: RecentSearches? = null

        fun get(context: Context): RecentSearches = instance ?: synchronized(this) {
            instance ?: RecentSearches(context.applicationContext.getSharedPreferences("settings_search", Context.MODE_PRIVATE)).also { instance = it }
        }

        fun clean(query: String): String = query.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(100)

        fun merged(list: List<String>, query: String, max: Int = MAX): List<String> {
            val q = clean(query)
            val key = SettingsMatch.normalize(q)
            if (key.isEmpty()) return list.take(max)
            return (listOf(q) + list.filter { SettingsMatch.normalize(it) != key }).take(max)
        }
    }

    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<String>> = _items

    fun add(query: String) {
        val next = merged(_items.value, query, max)
        if (next == _items.value) return
        prefs.edit().putString(KEY, next.joinToString("\n")).apply()
        _items.value = next
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
        _items.value = emptyList()
    }

    private fun read(): List<String> =
        prefs.getString(KEY, null)?.split('\n')?.map(::clean)?.filter { it.isNotEmpty() }?.take(max).orEmpty()
}
