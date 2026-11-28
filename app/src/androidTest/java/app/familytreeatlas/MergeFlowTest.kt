package app.familytreeatlas

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.io.Inspection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Phase 6 through the real app: a tree file opened from another app (as from Viber) is merged into
 * an existing tree on the merge screen, and the merge can be undone. Scenario:
 * spec/fixtures/merge/independent (26 + 32 persons, 20 in common).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MergeFlowTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private val c get() = (context.applicationContext as FamilyTreeAtlasApp).container

    private fun asset(path: String): File = File(context.cacheDir, path.substringAfterLast('/')).also { f ->
        assets.open(path).use { input -> f.outputStream().use { input.copyTo(it) } }
    }

    private fun s(id: Int, vararg args: Any) = context.getString(id, *args)

    /** With `-e screenshots true`, saves screenshots to the app's cache (to look at the screens). */
    private fun screenshot(name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        rule.waitForIdle()
        Thread.sleep(700) // the screen image lags behind the UI
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(context.cacheDir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Waits for a node; on timeout the failure shows what was on the screen instead. */
    private fun waitFor(matcher: androidx.compose.ui.test.SemanticsMatcher, timeout: Long = 10_000) {
        try {
            rule.waitUntil(timeout) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            val screen = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
                .joinToString("\n") { root -> root.children.joinToString("\n") { it.config.toString() } }
            val texts = rule.onAllNodes(androidx.compose.ui.test.hasText("", substring = true)).fetchSemanticsNodes()
                .map { it.config.toString().take(160) }
            throw AssertionError("Waited for ${matcher.description}. On screen: $texts", e).also { android.util.Log.e("MergeFlowTest", screen) }
        }
    }

    @Test
    fun receivedTreeIsMergedAndCanBeUndone() {
        val name = "A ${System.currentTimeMillis()}"
        val treeId = runBlocking {
            val i = c.importer.inspect(Uri.fromFile(asset("merge/independent/a.ged"))) as Inspection.Gedcom
            val id = c.importer.importGedcom(i, null).treeId
            c.repository.renameTree(id, name)
            id
        }
        try {
            // Someone sends b.ged; the user taps it in a messaging app.
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.fromFile(asset("merge/independent/b.ged")), "application/octet-stream")
                setClassName(context, MainActivity::class.java.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ActivityScenario.launch<MainActivity>(intent).use {
                val target = s(R.string.incoming_merge, name)
                waitFor(hasText(target))
                screenshot("incoming")
                rule.onNode(hasText(target)).performScrollTo().performClick()

                // Decide every suggestion: in this scenario every one is right.
                waitFor(hasTestTag("apply"), 20_000)
                screenshot("pair")
                var decided = 0
                while (rule.onAllNodes(hasTestTag("same")).fetchSemanticsNodes().isNotEmpty()) {
                    rule.onNode(hasTestTag("same")).performScrollTo().performClick()
                    rule.waitForIdle()
                    if (++decided > 40) break
                }
                rule.onNode(hasTestTag("apply")).performClick()
                waitFor(hasTestTag("open"), 20_000)
                screenshot("done")
            }

            val merged = runBlocking { c.repository.current(treeId)!! }
            assertEquals(26 + 32 - 20, TreeIndex(merged).persons.size)
            assertNotNull(c.repository.lastMerge(treeId))

            runBlocking { c.repository.undoMerge(treeId) }
            val restored = runBlocking { c.repository.current(treeId)!! }
            assertEquals(26, TreeIndex(restored).persons.size)
            assertNull(c.repository.lastMerge(treeId))
        } finally {
            runBlocking { c.repository.deleteTree(treeId) }
        }
    }
}
