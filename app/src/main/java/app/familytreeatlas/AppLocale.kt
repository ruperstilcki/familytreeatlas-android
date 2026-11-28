package app.familytreeatlas

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import app.familytreeatlas.data.Settings
import java.util.Locale

/**
 * App language: English, Serbian Latin (`sr-Latn`) or Serbian Cyrillic (`sr`), or the system's.
 * Android 13+ keeps it as the per-app language (also settable in system settings); older
 * versions get it by wrapping the activity's context.
 */
object AppLocale {
    const val SYSTEM = ""
    val choices = listOf(SYSTEM, "en", "sr-Latn", "sr")

    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val tag = Settings.language(base).ifEmpty { return base }
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    fun current(context: Context): String =
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
                .let { tags -> choices.firstOrNull { it.isNotEmpty() && tags.equals(it, ignoreCase = true) } ?: tags }
        } else {
            Settings.language(context)
        }

    fun set(activity: Activity, settings: Settings, tag: String) {
        settings.language = tag
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            activity.recreate()
        }
    }
}
