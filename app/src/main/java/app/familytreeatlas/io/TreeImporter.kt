package app.familytreeatlas.io

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.familytreeatlas.core.gedcom.GedcomCharset
import app.familytreeatlas.core.gedcom.GedcomCharsets
import app.familytreeatlas.core.gedcom.GedcomImport
import app.familytreeatlas.core.gedcom.GedcomLines
import app.familytreeatlas.core.gedcom.MediaResolver
import app.familytreeatlas.core.gedcom.ResolvedMedia
import app.familytreeatlas.core.io.FtaPackage
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeFormatException
import app.familytreeatlas.core.model.TreeJson
import app.familytreeatlas.core.model.mediaTypeOf
import app.familytreeatlas.data.PhotoStorage
import app.familytreeatlas.data.Settings
import app.familytreeatlas.data.TreeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

/** A picked file, looked at before importing. */
sealed interface Inspection {
    val name: String

    /** A Family Tree Atlas backup. */
    data class Fta(override val name: String, val file: File) : Inspection

    /**
     * GEDCOM (`.ged`, or zipped with its media as GEDZIP). [charset] is null when the user must
     * choose; [previews] then shows a few names in each candidate encoding.
     */
    data class Gedcom(
        override val name: String,
        val bytes: ByteArray,
        val zip: File?,
        val charset: GedcomCharset?,
        val previews: Map<GedcomCharset, List<String>>,
    ) : Inspection

    data class Unsupported(override val name: String) : Inspection
}

data class Imported(val treeId: String, val persons: Int, val warnings: List<String>)

/** Imports `.fta.zip`, GEDCOM 5.5.1/7.0 and GEDZIP as a new tree (SPEC §8). */
class TreeImporter(
    private val context: Context,
    private val repo: TreeRepository,
    private val photos: PhotoStorage,
    private val settings: Settings,
) {
    suspend fun inspect(uri: Uri): Inspection = withContext(Dispatchers.IO) {
        val name = displayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "tree"
        val tmp = File.createTempFile("import", ".bin", context.cacheDir)
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Cannot open $uri" }
            tmp.outputStream().use { input.copyTo(it) }
        }
        val isZip = tmp.inputStream().use { s -> ByteArray(4).also { s.read(it) } }.let { it[0] == 'P'.code.toByte() && it[1] == 'K'.code.toByte() }
        if (isZip) {
            ZipFile(tmp).use { zip ->
                if (zip.getEntry(FtaPackage.MANIFEST) != null && zip.getEntry(FtaPackage.TREE) != null) return@withContext Inspection.Fta(name, tmp)
                val ged = zip.entries().asSequence().firstOrNull { !it.isDirectory && it.name.lowercase().endsWith(".ged") }
                    ?: return@withContext Inspection.Unsupported(name)
                val bytes = zip.getInputStream(ged).use { it.readBytes() }
                return@withContext gedcom(name, bytes, tmp)
            }
        }
        val bytes = tmp.readBytes()
        tmp.delete()
        val looksLikeGedcom = bytes.size > 4 && GedcomCharsets.detect(bytes).let { enc ->
            (enc.charset ?: GedcomCharset.CP1252).decode(bytes.copyOfRange(enc.bomLength, minOf(bytes.size, 512))).trimStart().startsWith("0 HEAD")
        }
        if (looksLikeGedcom) gedcom(name, bytes, null) else Inspection.Unsupported(name)
    }

    private fun gedcom(name: String, bytes: ByteArray, zip: File?): Inspection.Gedcom {
        val charset = GedcomCharsets.detect(bytes).charset
        val previews = if (charset != null) emptyMap() else
            listOf(GedcomCharset.CP1250, GedcomCharset.CP1251).associateWith { names(GedcomCharsets.decode(bytes, it)) }
        return Inspection.Gedcom(name, bytes, zip, charset, previews)
    }

    /** A few names with letters outside ASCII, to show which encoding reads them right. */
    private fun names(text: String): List<String> = GedcomLines.parse(text).records
        .filter { it.tag == "INDI" }
        .mapNotNull { it.valueOf("NAME")?.replace("/", "")?.trim() }
        .sortedByDescending { n -> n.count { it.code > 127 } }
        .take(4)

    /** A file read into a tree (photos already stored), not yet saved as a tree. */
    data class Read(val tree: TreeFile, val warnings: List<String>)

    /**
     * Reads a GEDCOM or `.fta.zip` inspection; [charset] is required for GEDCOM when the
     * inspection has none. The person who sent a file is its contributor if the file does not say.
     */
    suspend fun read(inspection: Inspection, charset: GedcomCharset? = null): Read = when (inspection) {
        is Inspection.Fta -> readFta(inspection)
        // Someone else's records: they must not look like this user's (SPEC §9.4).
        is Inspection.Gedcom -> readGedcom(inspection, charset, contributor = null)
        is Inspection.Unsupported -> throw IllegalArgumentException("Unsupported file ${inspection.name}")
    }

    /** Imports a GEDCOM inspection as a new tree. */
    suspend fun importGedcom(g: Inspection.Gedcom, charset: GedcomCharset?): Imported = save(readGedcom(g, charset, settings.userId))

    /** Imports a `.fta.zip` as a new tree. */
    suspend fun importFta(f: Inspection.Fta): Imported = save(readFta(f))

    private suspend fun save(r: Read): Imported {
        val treeId = repo.importTree(r.tree)
        return Imported(treeId, r.tree.persons.count { !it.deleted }, r.warnings)
    }

    private suspend fun readGedcom(g: Inspection.Gedcom, charset: GedcomCharset?, contributor: String?): Read = withContext(Dispatchers.Default) {
        val cs = charset ?: g.charset ?: throw IllegalArgumentException("Choose an encoding")
        val text = GedcomCharsets.decode(g.bytes, cs)
        val zip = g.zip?.let { ZipFile(it) }
        try {
            val resolver = MediaResolver { path -> resolve(path, zip) }
            val result = GedcomImport.import(text, treeName(g.name), contributor = contributor, media = resolver)
            Read(result.tree, result.warnings)
        } finally {
            zip?.close()
            g.zip?.delete()
        }
    }

    /** `.fta.zip`: manifest check, tree.json, and photos (checked against their hash). */
    private suspend fun readFta(f: Inspection.Fta): Read = withContext(Dispatchers.IO) {
        try {
            ZipFile(f.file).use { zip ->
                FtaPackage.readManifest(zip.getInputStream(zip.getEntry(FtaPackage.MANIFEST)).use { it.readBytes().decodeToString() })
                val tree: TreeFile = TreeJson.decode(zip.getInputStream(zip.getEntry(FtaPackage.TREE)).use { it.readBytes().decodeToString() })
                val warnings = mutableListOf<String>()
                for (entry in zip.entries()) {
                    val sha = FtaPackage.shaOf(entry.name) ?: continue
                    val stored = zip.getInputStream(entry).use { photos.store(it, entry.name, mediaTypeOf(entry.name), expectedSha = sha) }
                    if (stored == null) warnings += "${entry.name}: content does not match its name; skipped"
                }
                Read(tree, warnings)
            }
        } finally {
            f.file.delete()
        }
    }

    /** A GEDCOM `FILE` path: an entry of the GEDZIP, or a photo this device already has. */
    private fun resolve(path: String, zip: ZipFile?): ResolvedMedia? {
        val clean = path.replace('\\', '/').removePrefix("./").removePrefix("file://")
        if (zip != null) {
            val entry = zip.getEntry(clean) ?: zip.getEntry(java.net.URLDecoder.decode(clean, "UTF-8")) ?: zip.entries().asSequence()
                .firstOrNull { !it.isDirectory && it.name.endsWith("/" + clean.substringAfterLast('/')) }
            if (entry != null) {
                val stored = zip.getInputStream(entry).use { photos.store(it, entry.name.substringAfterLast('/'), mediaTypeOf(entry.name)) } ?: return null
                return ResolvedMedia(stored.sha256, stored.mimeType, stored.width, stored.height)
            }
        }
        val sha = FtaPackage.shaOf(clean) ?: return null
        val stored = photos.existing(sha, mediaTypeOf(clean)) ?: return null
        return ResolvedMedia(stored.sha256, stored.mimeType, stored.width, stored.height)
    }

    private fun treeName(fileName: String) = fileName
        .removeSuffix(FtaPackage.EXTENSION).substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "GEDCOM" }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

/** User-facing reason an import failed. */
fun Throwable.importMessage(): String = when (this) {
    is TreeFormatException -> message ?: "Invalid file"
    else -> message ?: toString()
}
