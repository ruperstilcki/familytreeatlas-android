package app.familytreeatlas.data

import android.content.Context
import androidx.core.content.edit
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.newId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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

    private val calendarState = MutableStateFlow(if (prefs.getBoolean(KEY_JULIAN, false)) DateCalendar.JULIAN else DateCalendar.GREGORIAN)

    /**
     * The calendar every date is shown and typed in (SPEC §5.2): Gregorian, or Julian when the
     * user turns it on. Stored dates keep their own calendar; screens follow a change.
     */
    val calendar: StateFlow<DateCalendar> = calendarState

    fun setCalendar(value: DateCalendar) {
        prefs.edit { putBoolean(KEY_JULIAN, value == DateCalendar.JULIAN) }
        calendarState.value = value
    }

    private val graveLocationsState = MutableStateFlow(prefs.getBoolean(KEY_GRAVE_LOCATIONS, false))

    /**
     * Whether grave locations (cemetery and the grave on a map) are shown and entered anywhere in
     * the app (SPEC §5.2). Off by default; turning it off hides them but keeps them in the tree.
     */
    val graveLocations: StateFlow<Boolean> = graveLocationsState

    fun setGraveLocations(value: Boolean) {
        prefs.edit { putBoolean(KEY_GRAVE_LOCATIONS, value) }
        graveLocationsState.value = value
    }

    companion object {
        private const val KEY_USER_ID = "userId"
        private const val KEY_NAME = "displayName"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_JULIAN = "julianCalendar"
        private const val KEY_GRAVE_LOCATIONS = "graveLocations"

        /** Reads only the language, before the app is set up (from attachBaseContext). */
        fun language(context: Context): String =
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(KEY_LANGUAGE, "").orEmpty()
    }
}
