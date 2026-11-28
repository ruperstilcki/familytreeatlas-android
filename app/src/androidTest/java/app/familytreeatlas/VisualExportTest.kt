package app.familytreeatlas

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.chart.ChartScope
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.sample.SampleTrees
import app.familytreeatlas.io.ExportFormat
import app.familytreeatlas.io.ExportOptions
import app.familytreeatlas.io.PosterLayout
import app.familytreeatlas.ui.common.Labels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Phase 3 "done when" (ROADMAP): a tree of 500+ persons exports to PDF without crashing and
 * prints legibly. Uses a generated 600-person tree and the app's real exporter.
 */
@RunWith(AndroidJUnit4::class)
class VisualExportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val exporter get() = (context.applicationContext as FamilyTreeAtlasApp).container.exporter
    private val labels = Labels(context.resources)
    private val tree = SampleTrees.generate(600, seed = 7, name = "Test 600")

    private fun export(format: ExportFormat, options: ExportOptions, name: String): Pair<File, app.familytreeatlas.io.ExportResult> {
        val file = File(context.cacheDir, name).apply { delete() }
        val started = System.currentTimeMillis()
        val result = file.outputStream().use { exporter.write(tree, format, it, labels, options) }
        Log.i("VisualExportTest", "$name: ${file.length() / 1024} KB in ${System.currentTimeMillis() - started} ms, $result")
        return file to result
    }

    private fun <T> pdf(file: File, block: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use(block) }

    /** Share of pixels that are not white: the page has drawn content. */
    private fun ink(b: Bitmap): Double {
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        return px.count { it != Color.WHITE && Color.alpha(it) > 0 }.toDouble() / px.size
    }

    @Test
    fun treeIsBigEnough() {
        assertTrue(tree.persons.size >= 600)
    }

    @Test
    fun posterOnA4SheetsAtFullSize() {
        val (file, result) = export(ExportFormat.PDF_POSTER, ExportOptions(poster = PosterLayout.A4), "poster-a4.pdf")
        pdf(file) { r ->
            assertEquals(result.pages, r.pageCount)
            assertTrue("several sheets", r.pageCount > 2)
            // Every sheet, rendered at print size, has part of the chart on it: no blank paper.
            for (i in 1 until r.pageCount) r.openPage(i).use { page ->
                assertEquals(842 to 595, page.width to page.height) // landscape A4
                val bmp = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                assertTrue("sheet $i has content (${ink(bmp)})", ink(bmp) > 0.003)
                bmp.recycle()
            }
        }
        // Full size: names print at 13 pt.
        assertEquals(1.0, result.posterScale, 0.0)
    }

    @Test
    fun posterOnOnePage() {
        val (file, result) = export(ExportFormat.PDF_POSTER, ExportOptions(), "poster.pdf")
        pdf(file) { r ->
            assertEquals(1, r.pageCount)
            r.openPage(0).use { page ->
                assertTrue(page.width <= 14_400 && page.height <= 14_400)
                val bmp = Bitmap.createBitmap(page.width / 20 + 1, page.height / 20 + 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
        // Readable when printed: 13 pt names stay above 7.5 pt when scaled to fit one PDF page.
        assertTrue("scale ${result.posterScale}", result.posterScale >= 0.58)
    }

    @Test
    fun familyBook() {
        val (file, result) = export(ExportFormat.PDF_BOOK, ExportOptions(), "book.pdf")
        pdf(file) { r ->
            assertEquals(result.pages, r.pageCount)
            assertTrue(r.pageCount > 20)
            r.openPage(3).use { page ->
                val bmp = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                assertTrue(ink(bmp) > 0.005)
            }
        }
    }

    @Test
    fun pngIsStreamedAndWithinLimits() {
        val (file, _) = export(ExportFormat.PNG, ExportOptions(), "tree.png")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        assertTrue("${bounds.outWidth}x${bounds.outHeight}", maxOf(bounds.outWidth, bounds.outHeight) in 1..8192)
        val small = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 8 })
        assertTrue("decodes as a PNG", small != null && ink(small) > 0.01)
    }

    @Test
    fun svgOfAncestorsHidesLivingWhenAsked() {
        val index = TreeIndex(tree)
        // Some of the youngest people in the generated tree are already dead; pick a living one.
        val living = tree.persons.last { index.isLiving(it.id, 2026) }
        val scope = ChartScope.Generations(living.id, 4)
        val (plain, _) = export(ExportFormat.SVG, ExportOptions(scope = scope), "tree.svg")
        val (hidden, _) = export(ExportFormat.SVG, ExportOptions(scope = scope, hideLiving = true), "hidden.svg")
        val title = "<title>${living.givenNames} ${living.surname}</title>"
        assertTrue(plain.readText().contains(title))
        val text = hidden.readText()
        assertTrue(text.contains(context.getString(R.string.living_person)))
        assertFalse("the living person is hidden", text.contains(title))
    }
}
