package app.familytreeatlas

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
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** "Deceased" opens the death date; the grave location is there only when the setting is on (SPEC §5.2). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DeceasedAndGraveTest {
    @get:org.junit.Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val c get() = (context.applicationContext as FamilyTreeAtlasApp).container

    private fun s(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    private fun count(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().size
    private fun field(tag: String) = hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)))

    /** With `-e screenshots true`, saves screenshots to the app's cache (to look at the screens). */
    private fun screenshot(name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        rule.waitForIdle()
        Thread.sleep(700) // the screen image lags behind the UI
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        java.io.File(context.cacheDir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun deceasedOpensTheDeathDateAndTheGraveFollowsTheSetting() {
        val settings = c.settings
        val repo = c.repository
        settings.setGraveLocations(false)
        val treeName = "Grave ${System.currentTimeMillis()}"
        val (treeId, personId) = runBlocking {
            val id = repo.createTree(treeName)
            val editor = repo.editor(id)!!
            val p = editor.person("Petar", "Petrović", Sex.M)
            repo.save(id, listOf(p, editor.event(p.id, EventType.BIRTH, GenDate(year = 1960))))
            repo.setHomePerson(id, p.id)
            id to p.id
        }
        fun tree(): TreeFile = runBlocking { repo.current(treeId)!! }
        fun openProfile() {
            waitFor(hasText(treeName))
            rule.onNode(hasText(treeName)).performClick()
            waitFor(hasText(s(R.string.tree_open_profile)))
            rule.onNode(hasText(s(R.string.tree_open_profile))).performClick()
            waitFor(hasContentDescription(s(R.string.edit)))
        }
        fun edit() {
            rule.onNode(hasContentDescription(s(R.string.edit))).performClick()
            waitFor(hasTestTag("deceased"))
        }
        fun save() {
            rule.onNode(hasTestTag("save")).performScrollTo().performClick()
            waitFor(hasContentDescription(s(R.string.edit)))
        }
        fun back() = rule.onNode(hasContentDescription(s(R.string.back))).performClick()
        try {
            // Living: no death date and no grave on the form.
            openProfile()
            edit()
            assertEquals(0, count(field("deathDate")))
            screenshot("grave-1-living")

            // "Deceased" opens the death date; without the setting there is no grave.
            rule.onNode(hasTestTag("deceased")).performClick()
            waitFor(field("deathDate"))
            assertEquals(0, count(hasTestTag("grave")))
            rule.onNode(field("deathDate")).performScrollTo().performTextInput("2020")
            screenshot("grave-2-deceased")
            save()
            val index = TreeIndex(tree())
            assertEquals(GenDate(year = 2020, text = "2020"), index.death(personId)!!.date)
            assertNull(index.death(personId)!!.placeId)
            assertNull(index.person(personId)!!.living)
            assertEquals(0, count(hasTestTag("graveRow")))

            // Turn grave locations on in the settings.
            back(); back()
            waitFor(hasContentDescription(s(R.string.settings)))
            rule.onNode(hasContentDescription(s(R.string.settings))).performClick()
            waitFor(hasTestTag("graveLocations"))
            rule.onNode(hasTestTag("graveLocations")).performScrollTo().performClick()
            assertTrue(settings.graveLocations.value)
            screenshot("grave-3-settings")
            back()

            // Grave location: off until checked; the coordinates come from a Google Maps link.
            openProfile()
            edit()
            waitFor(hasTestTag("grave"))
            assertEquals(0, count(field("cemetery")))
            rule.onNode(hasTestTag("grave")).performScrollTo().performClick()
            waitFor(field("graveCoordinates"))
            rule.onNode(field("graveCoordinates")).performScrollTo()
                .performTextInput("https://www.google.com/maps/place/@44.81,20.47,17z/data=!3d44.8125!4d20.4612")
            waitFor(hasText(s(R.string.grave_cemetery_missing)))
            rule.onNode(field("cemetery")).performScrollTo().performTextInput("Novo groblje")
            waitFor(hasText(s(R.string.date_understood, "44.8125, 20.4612")))
            screenshot("grave-4-edit")
            save()
            val withGrave = TreeIndex(tree())
            val place = withGrave.places[withGrave.burial(personId)!!.placeId]!!
            assertEquals("Novo groblje", place.name)
            assertEquals(44.8125, place.lat!!, 0.0)
            assertEquals(20.4612, place.lng!!, 0.0)
            waitFor(hasText(s(R.string.grave_at, "Novo groblje")))
            screenshot("grave-5-profile")

            // Grave location unchecked: hidden everywhere, but nothing is deleted.
            edit()
            rule.onNode(hasTestTag("grave")).performScrollTo().performClick()
            assertEquals(0, count(field("cemetery")))
            save()
            val hidden = TreeIndex(tree())
            assertTrue(hidden.person(personId)!!.graveHidden)
            assertEquals(place, hidden.places[hidden.burial(personId)!!.placeId])
            assertEquals(0, count(hasText("Novo groblje", substring = true)))
            screenshot("grave-6-hidden")

            // Checked again: the stored grave comes back.
            edit()
            rule.onNode(hasTestTag("grave")).performScrollTo().performClick()
            waitFor(field("cemetery") and hasText("Novo groblje"))
            waitFor(field("graveCoordinates") and hasText("44.8125, 20.4612"))
            save()
            assertFalse(TreeIndex(tree()).person(personId)!!.graveHidden)
            waitFor(hasText(s(R.string.grave_at, "Novo groblje")))

            // Living after all: death and grave stay stored, but are not shown.
            edit()
            rule.onNode(hasTestTag("deceased")).performScrollTo().performClick()
            assertEquals(0, count(hasTestTag("grave")))
            assertEquals(0, count(field("deathDate")))
            save()
            val living = TreeIndex(tree())
            assertEquals(true, living.person(personId)!!.living)
            assertNull(living.death(personId))
            assertNull(living.burial(personId))
            assertEquals(GenDate(year = 2020, text = "2020"), living.events(personId).single { it.type == EventType.DEATH }.date)
            assertEquals(place.id, living.events(personId).single { it.type == EventType.BURIAL }.placeId)
            assertEquals(0, count(hasText(s(R.string.grave_at, "Novo groblje"))))
            assertEquals(0, count(hasText("† 2020")))
            screenshot("grave-7-living-again")

            // Deceased again: the saved death date and grave come back.
            edit()
            rule.onNode(hasTestTag("deceased")).performScrollTo().performClick()
            waitFor(field("deathDate") and hasText("2020"))
            rule.onNode(hasTestTag("grave")).performScrollTo()
            waitFor(field("cemetery") and hasText("Novo groblje"))
            waitFor(field("graveCoordinates") and hasText("44.8125, 20.4612"))
            screenshot("grave-8-deceased-again")
            save()
            val again = TreeIndex(tree())
            assertNull(again.person(personId)!!.living)
            assertEquals(GenDate(year = 2020, text = "2020"), again.death(personId)!!.date)
            assertEquals(place.id, again.burial(personId)!!.placeId)
            waitFor(hasText(s(R.string.grave_at, "Novo groblje")))

            // Grave locations off in the settings: no grave anywhere, the burial place included.
            settings.setGraveLocations(false)
            rule.waitUntil(10_000) { count(hasText("Novo groblje", substring = true)) == 0 }
            assertEquals(place.id, TreeIndex(tree()).burial(personId)!!.placeId)
        } finally {
            settings.setGraveLocations(false)
            runBlocking { repo.deleteTree(treeId) }
        }
    }
}
