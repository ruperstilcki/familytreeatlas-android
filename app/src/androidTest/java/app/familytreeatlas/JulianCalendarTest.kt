package app.familytreeatlas

import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.date.parseDateInput
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.DateCalendar.GREGORIAN
import app.familytreeatlas.core.model.DateCalendar.JULIAN
import app.familytreeatlas.core.model.DateQualifier.ABOUT
import app.familytreeatlas.core.model.DateQualifier.AFTER
import app.familytreeatlas.core.model.DateQualifier.BEFORE
import app.familytreeatlas.core.model.DateQualifier.BETWEEN
import app.familytreeatlas.core.model.DateQualifier.CALCULATED
import app.familytreeatlas.core.model.DateQualifier.ESTIMATED
import app.familytreeatlas.core.model.DateQualifier.FROM_TO
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.ui.common.Labels
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The Julian calendar setting (SPEC §5.2): every date shown and typed in one calendar. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class JulianCalendarTest {
    @get:org.junit.Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val c get() = (context.applicationContext as FamilyTreeAtlasApp).container

    private fun resources(tag: String): Resources {
        val config = Configuration(context.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tag)) }
        return context.createConfigurationContext(config).resources
    }

    private val dates = listOf(
        GenDate(year = 1912, month = 5, day = 6, calendar = JULIAN, text = "6.5.1912."),
        GenDate(year = 1912, month = 5, day = 19),
        GenDate(ABOUT, 1890, 3, calendar = JULIAN),
        GenDate(ESTIMATED, 1900, 1, 1),
        GenDate(CALCULATED, 1900, calendar = JULIAN),
        GenDate(BEFORE, 1900, 1, 1, calendar = JULIAN),
        GenDate(AFTER, 1899, 12, 25),
        GenDate(BETWEEN, 1880, 5, null, 1885, 6, 7),
        GenDate(FROM_TO, 1900, 1, 10, 1910, 6, 2, calendar = JULIAN),
        GenDate(FROM_TO, 1900),
        GenDate(FROM_TO, endYear = 1910, endMonth = 1, endDay = 5),
    )

    @Test
    fun dateFieldTextIsReadBackInEveryLanguageAndCalendar() {
        for (tag in listOf("en", "sr-Latn", "sr")) {
            val res = resources(tag)
            for (calendar in DateCalendar.entries) {
                val labels = Labels(res, calendar)
                for (d in dates) {
                    val text = labels.dateInput(d)
                    assertEquals("$tag $calendar \"$text\"", d.inCalendar(calendar).copy(text = null), parseDateInput(text, calendar)?.copy(text = null))
                }
            }
        }
    }

    @Test
    fun datesAreShownInTheChosenCalendarWithTheNote() {
        val res = resources("sr-Latn")
        val julianDay = GenDate(year = 1912, month = 5, day = 6, calendar = JULIAN)
        val gregorianDay = GenDate(year = 1912, month = 5, day = 19)
        val gregorian = Labels(res, GREGORIAN)
        val julian = Labels(res, JULIAN)
        assertEquals("19. 5. 1912.", gregorian.date(julianDay))
        assertEquals("6. 5. 1912.", julian.date(gregorianDay))
        assertEquals("6. 5. 1912.", julian.date(julianDay))
        assertNull(gregorian.calendarNote(gregorianDay))
        assertEquals("po julijanskom kalendaru", julian.calendarNote(gregorianDay))
        assertNull(julian.calendarNote(GenDate(text = "za vreme rata")))
        assertEquals("Datum rođenja (po julijanskom kalendaru)", julian.withCalendarNote("Datum rođenja"))
    }

    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun s(id: Int) = rule.activity.getString(id)

    /** With `-e screenshots true`, saves screenshots to the app's cache (to look at the screens). */
    private fun screenshot(name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        rule.waitForIdle()
        Thread.sleep(700) // the screen image lags behind the UI
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        java.io.File(context.cacheDir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun settingChangesEveryDateAndHowTypedDatesAreRead() {
        val settings = c.settings
        val repo = c.repository
        settings.setCalendar(GREGORIAN)
        val treeName = "Julian ${System.currentTimeMillis()}"
        val born = GenDate(year = 1912, month = 5, day = 19, text = "19.5.1912.")
        val (treeId, personId) = runBlocking {
            val id = repo.createTree(treeName)
            val editor = repo.editor(id)!!
            val p = editor.person("Petar", "Petrović", Sex.M)
            repo.save(id, listOf(p, editor.event(p.id, EventType.BIRTH, born)))
            repo.setHomePerson(id, p.id)
            id to p.id
        }
        fun birth() = runBlocking { TreeIndex(repo.current(treeId)!!).birth(personId)!!.date }
        fun openProfile() {
            waitFor(hasText(treeName))
            rule.onNode(hasText(treeName)).performClick()
            waitFor(hasText(s(R.string.tree_open_profile)))
            rule.onNode(hasText(s(R.string.tree_open_profile))).performClick()
        }
        try {
            val res = rule.activity.resources
            val note = res.getString(R.string.date_julian_note)

            // Gregorian: the stored date as it is, no note.
            openProfile()
            waitFor(hasText("∗ " + Labels(res, GREGORIAN).date(born)))
            assertEquals(0, rule.onAllNodes(hasText(note)).fetchSemanticsNodes().size)

            // Turn the Julian calendar on in the settings.
            rule.onNode(hasContentDescription(s(R.string.back))).performClick()
            rule.onNode(hasContentDescription(s(R.string.back))).performClick()
            waitFor(hasContentDescription(s(R.string.settings)))
            rule.onNode(hasContentDescription(s(R.string.settings))).performClick()
            waitFor(hasTestTag("julianCalendar"))
            rule.onNode(hasTestTag("julianCalendar")).performClick()
            assertEquals(JULIAN, settings.calendar.value)
            screenshot("julian-settings")
            rule.onNode(hasContentDescription(s(R.string.back))).performClick()

            // The same day, now in the Julian calendar, with the note under it.
            openProfile()
            waitFor(hasText("∗ " + Labels(res, JULIAN).date(born)))
            waitFor(hasText(note))
            screenshot("julian-profile")

            // Saving without touching the date keeps it as stored.
            rule.onNode(hasContentDescription(s(R.string.edit))).performClick()
            val field = hasSetTextAction() and hasAnyAncestor(hasTestTag("birthDate"))
            waitFor(field and hasText(Labels(res, JULIAN).dateInput(born)))
            rule.onNode(hasTestTag("save")).performScrollTo().performClick()
            waitFor(hasContentDescription(s(R.string.edit)))
            assertEquals(born, birth())

            // A typed date is read in the Julian calendar.
            rule.onNode(hasContentDescription(s(R.string.edit))).performClick()
            waitFor(field)
            rule.onNode(field).performScrollTo().performTextReplacement("1.1.1919.")
            waitFor(hasText(note)) // the reminder under the field
            screenshot("julian-edit")
            rule.onNode(hasTestTag("save")).performScrollTo().performClick()
            waitFor(hasContentDescription(s(R.string.edit)))
            assertEquals(GenDate(year = 1919, month = 1, day = 1, calendar = JULIAN, text = "1.1.1919."), birth())
        } finally {
            settings.setCalendar(GREGORIAN)
            runBlocking { repo.deleteTree(treeId) }
        }
    }
}
