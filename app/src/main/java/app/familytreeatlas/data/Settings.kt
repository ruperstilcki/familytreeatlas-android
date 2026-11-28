package app.familytreeatlas.data

import android.content.Context
import androidx.core.content.edit
import app.familytreeatlas.core.model.newId

/** Small per-device settings. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** This installation's user ID, written as `contributor` on every change (SPEC §5.1). */
    val userId: String = prefs.getString(KEY_USER_ID, null) ?: newId().also { id -> prefs.edit { putString(KEY_USER_ID, id) } }

    /** Name shown to others for this user's changes (used when trees are shared or merged). */
    var displayName: String
        get() = prefs.getString(KEY_NAME, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_NAME, value.trim()) }

    /** App language as a BCP 47 tag (`en`, `sr`, `sr-Latn`), or empty for the system language. */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "").orEmpty()
        set(value) = prefs.edit(commit = true) { putString(KEY_LANGUAGE, value) }

    companion object {
        private const val KEY_USER_ID = "userId"
        private const val KEY_NAME = "displayName"
        private const val KEY_LANGUAGE = "language"

        /** Reads only the language, before the app is set up (from attachBaseContext). */
        fun language(context: Context): String =
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(KEY_LANGUAGE, "").orEmpty()
    }
}
