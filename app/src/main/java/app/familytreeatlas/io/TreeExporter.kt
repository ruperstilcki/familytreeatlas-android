package app.familytreeatlas.io

import android.content.Context
import android.net.Uri
import app.familytreeatlas.R
import app.familytreeatlas.core.chart.ChartScope
import app.familytreeatlas.core.chart.ChartText
import app.familytreeatlas.core.chart.Privacy
import app.familytreeatlas.core.chart.SvgExport
import app.familytreeatlas.core.gedcom.GedcomExport
import app.familytreeatlas.core.io.CsvExport
import app.familytreeatlas.core.io.CsvHeaders
import app.familytreeatlas.core.io.FtaManifest
import app.familytreeatlas.core.io.FtaPackage
import app.familytreeatlas.core.layout.Branch
import app.familytreeatlas.core.layout.TreeLayout
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.TreeJson
import app.familytreeatlas.core.model.mediaPath
import app.familytreeatlas.core.model.nowTimestamp
import app.familytreeatlas.data.PhotoStorage
import app.familytreeatlas.data.Settings
import app.familytreeatlas.io.chart.ChartPainter
import app.familytreeatlas.io.chart.FamilyBook
import app.familytreeatlas.io.chart.Paper
import app.familytreeatlas.io.chart.PdfPoster
import app.familytreeatlas.io.chart.PngExport
import app.familytreeatlas.io.chart.PosterTexts
import app.familytreeatlas.ui.common.Labels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportFormat(val extension: String, val mimeType: String, val isChart: Boolean = false) {
    GEDCOM(".ged", "application/x-gedcom"),
    FTA(FtaPackage.EXTENSION, "application/zip"),
    CSV(".csv", "text/csv"),
    SVG(".svg", "image/svg+xml", isChart = true),
    PDF_POSTER(".pdf", "application/pdf", isChart = true),
    PDF_BOOK(".pdf", "application/pdf", isChart = true),
    PNG(".png", "image/png", isChart = true),
}

enum class PosterLayout { SINGLE, A4, A3 }

data class ExportOptions(
    /** SPEC §8.4: offered for every export. */
    val hideLiving: Boolean = false,
    val scope: ChartScope = ChartScope.WholeTree,
    val poster: PosterLayout = PosterLayout.SINGLE,
)

/** What to tell the user after saving. */
data class ExportResult(val pages: Int? = null, val pngSharp: Boolean = true, val posterScale: Double = 1.0)

/** Writes a tree as data (GEDCOM 5.5.1, `.fta.zip`, CSV) or as a chart (SVG, PDF, PNG); SPEC §8. */
class TreeExporter(private val context: Context, private val photos: PhotoStorage, private val settings: Settings) {
    private val appVersion: String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    fun fileName(tree: TreeFile, format: ExportFormat): String =
        tree.tree.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "tree" } + format.extension

    suspend fun export(tree: TreeFile, format: ExportFormat, uri: Uri, labels: Labels, options: ExportOptions = ExportOptions()): ExportResult =
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri, "wt").use { out ->
                requireNotNull(out) { "Cannot write $uri" }
                write(tree, format, out, labels, options)
            }
        }

    /**
     * Writes the tree into a file in the app's cache, for the system share sheet ("Send tree",
     * SPEC §10). The file is shared through the app's FileProvider.
     */
    suspend fun shareFile(tree: TreeFile, format: ExportFormat, labels: Labels, options: ExportOptions = ExportOptions()): java.io.File =
        withContext(Dispatchers.IO) {
            val dir = java.io.File(context.cacheDir, "exports").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val file = java.io.File(dir, fileName(tree, format))
            file.outputStream().use { write(tree, format, it, labels, options) }
            file
        }

    fun write(tree: TreeFile, format: ExportFormat, out: OutputStream, labels: Labels, options: ExportOptions = ExportOptions()): ExportResult {
        val t = if (options.hideLiving) Privacy.hideLiving(tree, currentYear(), context.getString(R.string.living_person)) else tree
        return when (format) {
            ExportFormat.GEDCOM -> { writeGedcom(t, out); ExportResult() }
            ExportFormat.FTA -> { writeFta(t, out); ExportResult() }
            ExportFormat.CSV -> { writeCsv(t, out, labels); ExportResult() }
            else -> writeChart(t, format, out, labels, options)
        }
    }

    /** GEDCOM 5.5.1, UTF-8 with a byte order mark (read correctly by Windows programs). */
    fun writeGedcom(tree: TreeFile, out: OutputStream) {
        out.write(BOM)
        out.write(GedcomExport.export(tree, appVersion, submitterName = settings.displayName).encodeToByteArray())
    }

    fun writeFta(tree: TreeFile, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            val manifest = FtaManifest(appVersion = appVersion, exportedAt = nowTimestamp(), treeId = tree.tree.id, contributor = settings.userId)
            zip.putNextEntry(ZipEntry(FtaPackage.MANIFEST)); zip.write(FtaPackage.manifest(manifest).encodeToByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry(FtaPackage.TREE)); zip.write(TreeJson.encode(tree).encodeToByteArray()); zip.closeEntry()
            val written = HashSet<String>()
            for (m in tree.media) {
                if (m.deleted || !written.add(m.mediaPath)) continue
                val file = photos.file(m).takeIf { it.exists() } ?: continue
                zip.putNextEntry(ZipEntry(m.mediaPath))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun writeCsv(tree: TreeFile, out: OutputStream, labels: Labels) {
        val r = context.resources
        val headers = CsvHeaders(
            id = "ID", givenNames = r.getString(R.string.person_given_names), surname = r.getString(R.string.person_surname),
            birthSurname = r.getString(R.string.person_birth_surname), nickname = r.getString(R.string.person_nickname),
            sex = r.getString(R.string.person_sex), birthDate = labels.withCalendarNote(r.getString(R.string.csv_birth_date)),
            birthPlace = r.getString(R.string.csv_birth_place), deathDate = labels.withCalendarNote(r.getString(R.string.csv_death_date)),
            deathPlace = r.getString(R.string.csv_death_place), parent1 = r.getString(R.string.csv_parent, 1),
            parent2 = r.getString(R.string.csv_parent, 2), partners = r.getString(R.string.csv_partners),
        )
        out.write(BOM) // Excel needs it to read UTF-8
        val index = TreeIndex(tree)
        val csv = CsvExport.persons(tree, headers, labels::sex, labels::date, labels::place, placeShown = { labels.showsPlace(it, index) })
        out.write(csv.encodeToByteArray())
    }

    /** The chart layout for the options, the same one the screen uses. */
    fun layout(tree: TreeFile, scope: ChartScope): Pair<TreeIndex, TreeLayout> {
        val index = TreeIndex(tree)
        val valid = scope.focusId == null || scope.focusId in index.persons
        return index to (if (valid) scope else ChartScope.WholeTree).layout(index, ChartText.STYLE)
    }

    private fun writeChart(tree: TreeFile, format: ExportFormat, out: OutputStream, labels: Labels, options: ExportOptions): ExportResult {
        val (index, layout) = layout(tree, options.scope)
        val title = tree.tree.name
        // Box years and the date are in the chosen calendar; with the Julian one, the subtitle says so.
        val subtitle = scopeText(options.scope, index, labels) + " · " + labels.withCalendarNote(labels.date(today()))
        val boxes = HashMap<String, app.familytreeatlas.core.chart.BoxText>()
        val text = { id: String -> boxes.getOrPut(id) { labels.box(index, id) } }
        return when (format) {
            ExportFormat.SVG -> {
                out.write(SvgExport.render(layout, text, title, subtitle, options.scope.focusId).encodeToByteArray())
                ExportResult()
            }
            ExportFormat.PNG -> {
                val r = PngExport.write(out, layout, ChartPainter(layout, text, options.scope.focusId), title, subtitle)
                ExportResult(pngSharp = r.sharp)
            }
            ExportFormat.PDF_POSTER -> {
                val painter = ChartPainter(layout, text, options.scope.focusId)
                val r = when (options.poster) {
                    PosterLayout.SINGLE -> PdfPoster.singlePage(out, layout, painter, title, subtitle)
                    PosterLayout.A4, PosterLayout.A3 -> PdfPoster.tiled(
                        out, layout, painter, if (options.poster == PosterLayout.A4) Paper.A4 else Paper.A3, title, subtitle, posterTexts(),
                    )
                }
                ExportResult(pages = r.pages, posterScale = r.scale)
            }
            ExportFormat.PDF_BOOK -> ExportResult(pages = FamilyBook(context.resources, labels).write(out, index, options.scope, layout, title, subtitle))
            else -> error("not a chart: $format")
        }
    }

    fun scopeText(scope: ChartScope, index: TreeIndex, labels: Labels): String {
        val name = scope.focusId?.let { labels.name(index.person(it)) }.orEmpty()
        return when (scope) {
            ChartScope.WholeTree -> context.getString(R.string.scope_whole)
            is ChartScope.Ancestors -> context.getString(R.string.scope_ancestors, name)
            is ChartScope.Descendants -> context.getString(R.string.scope_descendants, name)
            is ChartScope.Generations -> context.getString(R.string.scope_generations, name)
            is ChartScope.BranchOf -> context.getString(if (scope.branch == Branch.FIRST_PARENT) R.string.scope_branch_first else R.string.scope_branch_second, name)
        }
    }

    private fun posterTexts() = PosterTexts(
        overview = context.getString(R.string.poster_overview),
        sheet = { code, row, rows, col, cols -> context.getString(R.string.poster_sheet, code, row, rows, col, cols) },
        glue = context.getString(R.string.poster_glue),
    )

    private fun today(): GenDate = Calendar.getInstance().let {
        GenDate(year = it.get(Calendar.YEAR), month = it.get(Calendar.MONTH) + 1, day = it.get(Calendar.DAY_OF_MONTH))
    }

    private fun currentYear() = Calendar.getInstance().get(Calendar.YEAR)

    private companion object {
        val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }
}
