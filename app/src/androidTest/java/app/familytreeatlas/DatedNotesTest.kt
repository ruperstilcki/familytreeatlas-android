package app.familytreeatlas

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.model.DateQualifier
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeIndex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Notes with an optional date, shown as a dated list on the profile (SPEC §5.1). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DatedNotesTest {
    @get:org.junit.Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val c get() = (context.applicationContext as FamilyTreeAtlasApp).container

    private fun s(id: Int) = rule.activity.getString(id)
    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    private fun field(tag: String) = hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)))

    /** Scrolls the profile to [matcher] (rows of a lazy list exist only when on screen). */
    private fun show(matcher: SemanticsMatcher) {
        rule.waitUntil(10_000) { rule.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().size == 1 }
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
        waitFor(matcher)
    }

    /** With `-e screenshots true`, saves screenshots to the app's cache (to look at the screens). */
    private fun screenshot(name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        rule.waitForIdle()
        Thread.sleep(700) // the screen image lags behind the UI
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        java.io.File(context.cacheDir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun notesWithAndWithoutDates() {
        val repo = c.repository
        val treeName = "Notes ${System.currentTimeMillis()}"
        val (treeId, milan) = runBlocking {
            val id = repo.createTree(treeName)
            val milan = repo.editor(id)!!.person("Milan", "Petrović", Sex.M)
            repo.save(id, listOf(milan))
            repo.setHomePerson(id, milan.id)
            id to milan.id
        }
        fun notes() = TreeIndex(runBlocking { repo.current(treeId)!! }).notes(milan)

        fun addNote(date: String?, text: String) {
            show(hasText(s(R.string.note_add)))
            rule.onNode(hasText(s(R.string.note_add))).performClick()
            waitFor(field("noteText"))
            if (date != null) rule.onNode(field("noteDate")).performTextInput(date)
            rule.onNode(field("noteText")).performTextInput(text)
            if (date == null) screenshot("notes-1-dialog")
            rule.onNode(hasText(s(R.string.save))).performClick()
        }

        try {
            waitFor(hasText(treeName))
            rule.onNode(hasText(treeName)).performClick()
            waitFor(hasText(s(R.string.tree_open_profile)))
            rule.onNode(hasText(s(R.string.tree_open_profile))).performClick()
            waitFor(hasContentDescription(s(R.string.edit)))

            addNote(null, "Voleo je da peva.")
            addNote("1941", "Preselio se u Beograd.")
            addNote("oko 1937", "Napravio kuću.")
            rule.waitUntil(10_000) { notes().size == 3 }

            // Dated notes come first, in date order; the year alone is enough.
            assertEquals(listOf("Napravio kuću.", "Preselio se u Beograd.", "Voleo je da peva."), notes().map { it.text })
            assertEquals(listOf(1937, 1941, null), notes().map { it.date?.year })
            assertEquals(DateQualifier.ABOUT, notes().first().date?.qualifier)
            show(hasText("Napravio kuću.", substring = true))
            screenshot("notes-2-profile")

            // A date can be added to a note later, and taken off again.
            rule.onNode(hasText("Voleo je da peva.", substring = true)).performClick()
            waitFor(field("noteDate"))
            rule.onNode(field("noteDate")).performTextInput("12.5.1950")
            rule.onNode(hasText(s(R.string.save))).performClick()
            rule.waitUntil(10_000) { notes().last().date != null }
            assertEquals(listOf(1937, 1941, 1950), notes().map { it.date?.year })

            show(hasText("Napravio kuću.", substring = true))
            rule.onNode(hasText("Napravio kuću.", substring = true)).performClick()
            waitFor(field("noteDate"))
            rule.onNode(field("noteDate")).performTextReplacement("")
            rule.onNode(hasText(s(R.string.save))).performClick()
            rule.waitUntil(10_000) { notes().last().text == "Napravio kuću." }
            assertEquals(listOf(1941, 1950, null), notes().map { it.date?.year })
        } finally {
            runBlocking { repo.deleteTree(treeId) }
        }
    }
}
