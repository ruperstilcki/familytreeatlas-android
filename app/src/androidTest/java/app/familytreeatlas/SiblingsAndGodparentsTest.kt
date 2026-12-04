package app.familytreeatlas

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.SiblingKind
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Brothers, sisters, half-siblings and kumovi added from the profile (SPEC §5.2). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SiblingsAndGodparentsTest {
    @get:org.junit.Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val c get() = (context.applicationContext as FamilyTreeAtlasApp).container

    private fun s(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    /** Scrolls the profile to [matcher] (rows of a lazy list exist only when on screen). */
    private fun show(matcher: SemanticsMatcher) {
        // While the screens change, the old list is still there too.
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
    fun siblingsHalfSiblingsAndKumovi() {
        val repo = c.repository
        val treeName = "Siblings ${System.currentTimeMillis()}"
        val ids = runBlocking {
            val id = repo.createTree(treeName)
            val editor = repo.editor(id)!!
            val ana = editor.person("Ana", "Petrović", Sex.F)
            val stevan = editor.person("Stevan", "Marković", Sex.M)
            repo.save(id, listOf(ana, stevan))
            val milan = repo.editor(id)!!.person("Milan", "Petrović", Sex.M)
            repo.save(id, repo.editor(id)!!.addParent(ana.id, milan))
            repo.setHomePerson(id, ana.id)
            listOf(id, ana.id, milan.id, stevan.id)
        }
        val (treeId, ana, milan, stevan) = ids
        fun tree(): TreeFile = runBlocking { repo.current(treeId)!! }
        fun siblings() = TreeIndex(tree()).siblings(ana).associate { it.person.givenNames to it.kind }

        fun chip(text: Int) {
            show(hasText(s(text)))
            rule.onNode(hasText(s(text))).performScrollTo().performClick()
        }
        fun fillAndSave(given: String) {
            waitFor(hasTestTag("given"))
            rule.onNode(hasTestTag("given")).performTextInput(given)
            rule.onNode(hasTestTag("save")).performScrollTo().performClick()
            waitFor(hasContentDescription(s(R.string.edit)))
        }
        fun addSibling(kind: Int, given: String) {
            chip(R.string.add_sibling)
            waitFor(hasText(s(kind)))
            rule.onNode(hasText(s(kind))).performClick()
            fillAndSave(given)
        }

        try {
            waitFor(hasText(treeName))
            rule.onNode(hasText(treeName)).performClick()
            waitFor(hasText(s(R.string.tree_open_profile)))
            rule.onNode(hasText(s(R.string.tree_open_profile))).performClick()
            waitFor(hasContentDescription(s(R.string.edit)))

            // A sister joins Ana's family: same father.
            addSibling(R.string.sibling_sister, "Mila")
            assertEquals(mapOf("Mila" to SiblingKind.FULL), siblings())
            val mila = tree().persons.single { it.givenNames == "Mila" }
            assertEquals(Sex.F, mila.sex)
            assertEquals("Petrović", mila.surname)
            assertEquals(milan, TreeIndex(tree()).parents(mila.id).first?.id)
            show(hasText(s(R.string.sibling_sister)))

            // A half-brother on the father's side: Milan's new family, the mother unknown.
            addSibling(R.string.half_brother_father, "Marko")
            assertEquals(SiblingKind.HALF_FATHER, siblings()["Marko"])
            val marko = tree().persons.single { it.givenNames == "Marko" }
            assertEquals(milan to null, TreeIndex(tree()).parents(marko.id).let { it.first?.id to it.second?.id })
            show(hasText(s(R.string.half_brother_father)))

            // Another one: Milan now has a second family, so the app asks which; Marko's is first.
            chip(R.string.add_sibling)
            waitFor(hasText(s(R.string.half_sister_father)))
            rule.onNode(hasText(s(R.string.half_sister_father))).performClick()
            waitFor(hasText(s(R.string.family_new_mother)))
            screenshot("siblings-1-choose-family")
            rule.onAllNodes(hasText(s(R.string.ok)))[0].performClick()
            fillAndSave("Lena")
            val lena = tree().persons.single { it.givenNames == "Lena" }
            assertEquals(TreeIndex(tree()).birthFamily(marko.id), TreeIndex(tree()).birthFamily(lena.id))
            assertEquals(SiblingKind.HALF_FATHER, siblings()["Lena"])
            screenshot("siblings-2-profile")

            // Kršteni kum from the tree.
            chip(R.string.add_kum)
            waitFor(hasText(s(R.string.kum_from_tree)))
            rule.onNode(hasText(s(R.string.kum_from_tree))).performClick()
            waitFor(hasTestTag("pickQuery"))
            rule.onNode(hasTestTag("pickQuery")).performTextInput("Stevan")
            waitFor(hasText("Stevan Marković"))
            rule.onNode(hasText("Stevan Marković")).performClick()
            rule.waitUntil(10_000) { TreeIndex(tree()).associations(ana).isNotEmpty() }
            assertEquals(listOf(stevan to AssociationRole.GODPARENT), TreeIndex(tree()).associations(ana).map { it.associateId to it.role })
            show(hasText(s(R.string.godfather)))

            // A new person as kuma.
            chip(R.string.add_kum)
            waitFor(hasText(s(R.string.kum_new_person)))
            rule.onNode(hasText(s(R.string.kum_new_person))).performClick()
            fillAndSave("Vesna")
            val vesna = tree().persons.single { it.givenNames == "Vesna" }
            assertEquals(null, vesna.surname)
            assertEquals(setOf(stevan, vesna.id), TreeIndex(tree()).associations(ana).map { it.associateId }.toSet())
            screenshot("kumovi-1-profile")

            // The kum's profile lists the godchild.
            show(hasText("Stevan Marković"))
            rule.onNode(hasText("Stevan Marković")).performClick()
            waitFor(hasText(s(R.string.godchild)))
            screenshot("kumovi-2-kum")
            rule.onNode(hasContentDescription(s(R.string.back))).performClick()

            // Removing a kumstvo keeps the person.
            show(hasText("Stevan Marković"))
            rule.onAllNodes(hasContentDescription(s(R.string.kum_remove)))[0].performClick()
            waitFor(hasText(s(R.string.kum_remove)))
            rule.onNode(hasText(s(R.string.kum_remove))).performClick()
            rule.waitUntil(10_000) { TreeIndex(tree()).associations(ana).size == 1 }
            assertEquals(listOf(vesna.id), TreeIndex(tree()).associations(ana).map { it.associateId })
            assertNotNull(TreeIndex(tree()).person(stevan))
        } finally {
            runBlocking { repo.deleteTree(treeId) }
        }
    }
}
