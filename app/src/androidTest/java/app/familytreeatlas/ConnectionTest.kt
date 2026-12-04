package app.familytreeatlas

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.model.Sex
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** The connection between chosen people: chips, the path in words, and the ways in (SPEC §6). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ConnectionTest {
    @get:org.junit.Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val c get() = (context.applicationContext as FamilyTreeAtlasApp).container

    private fun s(id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun waitFor(matcher: SemanticsMatcher) = rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    private fun waitGone(matcher: SemanticsMatcher) = rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }

    /** With `-e screenshots true`, saves screenshots to the app's cache (to look at the screens). */
    private fun screenshot(name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        rule.waitForIdle()
        Thread.sleep(700) // the screen image lags behind the UI
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        java.io.File(context.cacheDir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun cousinsFromTheTreeAndFromTheProfile() {
        val repo = c.repository
        val treeName = "Connection ${System.currentTimeMillis()}"
        val treeId = runBlocking {
            val id = repo.createTree(treeName)
            suspend fun editor() = repo.editor(id)!!
            val marko = editor().person("Marko", "Petrović", Sex.M)
            repo.save(id, listOf(marko))
            val petar = editor().person("Petar", "Petrović", Sex.M)
            repo.save(id, editor().addParent(marko.id, petar))
            val jovan = editor().person("Jovan", "Petrović", Sex.M)
            repo.save(id, editor().addParent(petar.id, jovan))
            val mara = editor().person("Mara", "Petrović", Sex.F)
            repo.save(id, editor().addSibling(petar.id, mara))
            val ana = editor().person("Ana", "Petrović", Sex.F)
            repo.save(id, editor().addChild(mara.id, ana))
            repo.setHomePerson(id, marko.id)
            id
        }
        val path = listOf(
            "Marko Petrović",
            "${s(R.string.step_father)} Petar Petrović",
            "${s(R.string.step_sister)} Mara Petrović",
            "${s(R.string.step_daughter)} Ana Petrović",
        ).joinToString(" › ")

        fun pickAna() {
            waitFor(hasTestTag("pickQuery"))
            rule.onNode(hasTestTag("pickQuery")).performTextInput("Ana")
            waitFor(hasText("Ana Petrović"))
            rule.onNode(hasText("Ana Petrović")).performClick()
        }

        try {
            waitFor(hasText(treeName))
            rule.onNode(hasText(treeName)).performClick()
            waitFor(hasText(s(R.string.tree_open_profile)))

            // From the tree: the centre person is the first chip; Ana is added by search.
            rule.onNode(hasContentDescription(s(R.string.tree_connection_show))).performClick()
            waitFor(hasText(s(R.string.tree_connection_hint)))
            rule.onNode(hasText("Marko Petrović")).assertExists()
            rule.onNode(hasText(s(R.string.tree_connection_add))).performClick()
            pickAna()
            waitFor(hasText(path))
            rule.onNode(hasText("Ana Petrović")).assertExists()
            screenshot("connection-1-cousins")

            // Removing a chip, then closing the connection, brings the tree back.
            rule.onNode(hasContentDescription(s(R.string.tree_connection_remove, "Ana Petrović"))).performClick()
            waitFor(hasText(s(R.string.tree_connection_hint)))
            rule.onNode(hasContentDescription(s(R.string.tree_connection_close))).performClick()
            waitFor(hasText(s(R.string.tree_open_profile)))

            // From the profile: "Connection with…".
            rule.onNode(hasText(s(R.string.tree_open_profile))).performClick()
            waitFor(hasContentDescription(s(R.string.more)))
            rule.onNode(hasContentDescription(s(R.string.more))).performClick()
            waitFor(hasText(s(R.string.person_connection)))
            rule.onNode(hasText(s(R.string.person_connection))).performClick()
            pickAna()
            waitFor(hasText(path))
            screenshot("connection-2-from-profile")

            // Back closes the connection and shows the tree.
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            waitGone(hasText(path))
            waitFor(hasText(s(R.string.tree_open_profile)))
        } finally {
            runBlocking { repo.deleteTree(treeId) }
        }
    }
}
