package app.familytreeatlas.io

import android.content.Context
import android.net.Uri
import app.familytreeatlas.R
import app.familytreeatlas.core.gedcom.GedcomExport
import app.familytreeatlas.core.io.CsvExport
import app.familytreeatlas.core.io.CsvHeaders
import app.familytreeatlas.core.io.FtaManifest
import app.familytreeatlas.core.io.FtaPackage
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeJson
import app.familytreeatlas.core.model.mediaPath
import app.familytreeatlas.core.model.nowTimestamp
import app.familytreeatlas.data.PhotoStorage
import app.familytreeatlas.data.Settings
import app.familytreeatlas.ui.common.Labels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportFormat(val extension: String, val mimeType: String) {
    GEDCOM(".ged", "application/x-gedcom"),
    FTA(FtaPackage.EXTENSION, "application/zip"),
    CSV(".csv", "text/csv"),
}

/** Writes a tree as GEDCOM 5.5.1, `.fta.zip` or CSV (SPEC §8). */
class TreeExporter(private val context: Context, private val photos: PhotoStorage, private val settings: Settings) {
    private val appVersion: String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    fun fileName(tree: TreeFile, format: ExportFormat): String =
        tree.tree.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "tree" } + format.extension

    suspend fun export(tree: TreeFile, format: ExportFormat, uri: Uri, labels: Labels) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri, "wt").use { out ->
            requireNotNull(out) { "Cannot write $uri" }
            when (format) {
                ExportFormat.GEDCOM -> writeGedcom(tree, out)
                ExportFormat.FTA -> writeFta(tree, out)
                ExportFormat.CSV -> writeCsv(tree, out, labels)
            }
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
            sex = r.getString(R.string.person_sex), birthDate = r.getString(R.string.csv_birth_date),
            birthPlace = r.getString(R.string.csv_birth_place), deathDate = r.getString(R.string.csv_death_date),
            deathPlace = r.getString(R.string.csv_death_place), parent1 = r.getString(R.string.csv_parent, 1),
            parent2 = r.getString(R.string.csv_parent, 2), partners = r.getString(R.string.csv_partners),
        )
        out.write(BOM) // Excel needs it to read UTF-8
        out.write(CsvExport.persons(tree, headers, labels::sex, labels::date, labels::place).encodeToByteArray())
    }

    private companion object {
        val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }
}
