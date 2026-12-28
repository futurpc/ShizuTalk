package app.shizutalk.ui

import android.app.LocaleConfig
import android.app.LocaleManager
import android.icu.text.ListFormatter
import android.content.Context
import android.os.LocaleList
import android.view.View
import androidx.annotation.StringRes
import androidx.core.text.layoutDirection
import app.shizutalk.R
import java.util.Locale

object AppLanguage {
    class Language(val tag: String, @StringRes val name: Int)

    val languages = listOf(
        Language("en", R.string.lang_en),
        Language("es", R.string.lang_es),
        Language("pt", R.string.lang_pt),
        Language("hi", R.string.lang_hi),
        Language("id", R.string.lang_id),
        Language("ru", R.string.lang_ru),
        Language("de", R.string.lang_de),
        Language("fr", R.string.lang_fr),
        Language("ja", R.string.lang_ja),
        Language("ar", R.string.lang_ar),
        Language("tr", R.string.lang_tr),
        Language("he", R.string.lang_he),
    )

    @Volatile private var supported: Set<String>? = null

    fun key(locale: Locale): String = when (val l = locale.language) {
        "iw" -> "he"
        "in" -> "id"
        "ji" -> "yi"
        else -> l
    }

    private fun supported(context: Context): Set<String> = supported ?: buildSet {
        add("en")
        runCatching { LocaleConfig(context).supportedLocales }.getOrNull()?.let { list ->
            for (i in 0 until list.size()) add(key(list[i]))
        }
    }.also { supported = it }

    private fun LocaleList.asList(): List<Locale> = (0 until size()).map { get(it) }

    fun resolve(wanted: List<Locale>, have: Set<String>): Locale = wanted.firstOrNull { key(it) in have } ?: Locale.ENGLISH

    fun indexOf(locale: Locale?, tags: List<String> = languages.map { it.tag }): Int {
        if (locale == null || locale.language.isEmpty()) return -1
        val wanted = key(locale)
        return tags.indexOfFirst { key(Locale.forLanguageTag(it)) == wanted }
    }

    fun tagFor(tag: String, system: List<Locale>): String {
        val wanted = key(Locale.forLanguageTag(tag))
        return system.firstOrNull { key(it) == wanted }?.toLanguageTag() ?: tag
    }

    fun ui(context: Context): Locale = resolve(context.resources.configuration.locales.asList(), supported(context))

    fun isRtl(context: Context): Boolean = ui(context).layoutDirection == View.LAYOUT_DIRECTION_RTL

    fun list(context: Context, items: List<String>): String = ListFormatter.getInstance(ui(context)).format(items)

    private fun manager(context: Context): LocaleManager? = context.getSystemService(LocaleManager::class.java)

    fun chosen(context: Context): Int = indexOf(manager(context)?.applicationLocales?.takeUnless { it.isEmpty }?.get(0))

    fun phoneLocales(context: Context): List<Locale> = manager(context)?.systemLocales?.asList().orEmpty()

    fun device(context: Context): Language {
        val system = phoneLocales(context)
        return languages.getOrNull(indexOf(resolve(system, supported(context)))) ?: languages[0]
    }

    fun choose(context: Context, index: Int) {
        val manager = manager(context) ?: return
        val language = languages.getOrNull(index)
        manager.applicationLocales = if (language == null) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(tagFor(language.tag, manager.systemLocales.asList()))
        }
    }
}
