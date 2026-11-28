package app.familytreeatlas

import android.content.pm.PackageManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.layout.LayoutMode
import app.familytreeatlas.core.layout.TreeLayouts
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.text.searchPersons
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 1 "done when" (ROADMAP): a 3-generation tree can be made, shown and searched without
 * internet. Drives the real UI; the app has no INTERNET permission at all.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PhaseOneFlowTest {
    @get:org.junit.Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun s(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun waitFor(text: String) = rule.waitUntil(5_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun fillPerson(given: String, sex: Int?, birth: String) {
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("given")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasTestTag("given")).performTextInput(given)
        sex?.let { rule.onNode(hasText(s(it))).performClick() }
        rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("birthDate"))).performScrollTo().performTextInput(birth)
        rule.onNode(hasTestTag("save")).performScrollTo().performClick()
    }

    @Test
    fun appCannotUseTheInternet() {
        val pm = rule.activity.packageManager
        assertEquals(PackageManager.PERMISSION_DENIED, pm.checkPermission(android.Manifest.permission.INTERNET, rule.activity.packageName))
    }

    @Test
    fun buildShowAndSearchThreeGenerations() {
        val treeName = "Test ${System.currentTimeMillis()}"

        // New tree
        rule.onAllNodes(hasText(s(R.string.tree_create))).onFirst().performClick()
        rule.onNode(hasSetTextAction()).performTextReplacement(treeName)
        rule.onNode(hasText(s(R.string.save))).performClick()

        // Generation 1: Ana, then her parents from the tree screen's quick actions
        waitFor(s(R.string.tree_add_first))
        rule.onNode(hasText(s(R.string.tree_add_first))).performClick()
        rule.onNode(hasTestTag("surname")).performTextInput("Petrović")
        fillPerson("Ana", R.string.sex_female, "15.3.1990.")

        waitFor("Ana Petrović")
        rule.onNode(hasText(s(R.string.add_parent))).performClick()
        fillPerson("Milan", R.string.sex_male, "oko 1960")
        waitFor(s(R.string.add_parent))
        rule.onNode(hasText(s(R.string.add_parent))).performClick()
        fillPerson("Jelena", R.string.sex_female, "1962")

        // Generation 3: find Milan by search, add his father from his profile
        waitFor("Ana Petrović")
        rule.onNode(hasContentDescription(s(R.string.search))).performClick()
        rule.onNode(hasTestTag("query")).performTextInput("milan")
        waitFor("Milan Petrović")
        rule.onNode(hasText("Milan Petrović")).performClick()
        waitFor(s(R.string.add_parent))
        rule.onNode(hasText(s(R.string.add_parent))).performScrollTo().performClick()
        fillPerson("Petar", R.string.sex_male, "1930")
        waitFor("Petar Petrović")

        // Check the stored tree, its chart and search (Cyrillic query, Latin data)
        val repo = (rule.activity.application as FamilyTreeAtlasApp).container.repository
        runBlocking {
            val summary = repo.trees().first().first { it.name == treeName }
            val file = repo.current(summary.id)!!
            val index = TreeIndex(file)
            val byName = file.persons.associateBy { it.givenNames }
            val ana = byName.getValue("Ana")
            assertEquals(ana.id, file.tree.homePersonId)
            assertEquals(byName["Milan"] to byName["Jelena"], index.parents(ana.id))
            assertEquals(byName["Petar"] to null, index.parents(byName.getValue("Milan").id))
            assertEquals(1990, index.birth(ana.id)?.date?.year)

            val layout = TreeLayouts.layout(index, ana.id, LayoutMode.ANCESTORS, 3, 3)
            assertEquals(setOf(0, -1, -2), layout.boxes.map { it.generation }.toSet())
            assertEquals(4, layout.boxes.size)

            assertEquals(4, searchPersons(file.persons, "Петровић").size)
            assertFalse(searchPersons(file.persons, "петар").isEmpty())

            // -e keepTree true keeps the tree, e.g. to look at it after the test.
            if (InstrumentationRegistry.getArguments().getString("keepTree") != "true") repo.deleteTree(summary.id)
        }
    }
}
