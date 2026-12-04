package app.familytreeatlas

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.familytreeatlas.core.gedcom.GedcomCharset
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.io.Inspection
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Phase 2 "done when" (ROADMAP) through the app's real importer, exporter, database and photo
 * storage: GEDCOM from MyHeritage imports, and after export and re-import the tree is identical.
 */
@RunWith(AndroidJUnit4::class)
class ImportExportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
    private val app get() = context.applicationContext as FamilyTreeAtlasApp
    private val c get() = app.container
    private val created = mutableListOf<String>()

    @After
    fun cleanUp() = runBlocking { created.forEach { c.repository.deleteTree(it) } }

    private fun asset(path: String): Uri {
        val f = File(context.cacheDir, path.substringAfterLast('/'))
        testAssets.open(path).use { input -> f.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(f)
    }

    private fun temp(name: String) = File(context.cacheDir, name).also { it.delete() }

    private suspend fun importUri(uri: Uri, charset: GedcomCharset? = null): TreeFile {
        val imported = when (val i = c.importer.inspect(uri)) {
            is Inspection.Fta -> c.importer.importFta(i)
            is Inspection.Gedcom -> c.importer.importGedcom(i, charset)
            is Inspection.Unsupported -> error("unsupported ${i.name}")
        }
        created += imported.treeId
        return c.repository.current(imported.treeId)!!
    }

    /** Everything but the tree ID (a second import gets a new one) and the import time. */
    private fun TreeFile.essence(): List<Any?> = listOf(tree.name, tree.homePersonId, gedcomRecords) + records.map { r ->
        when (r) {
            is app.familytreeatlas.core.model.Person -> r.copy(createdAt = "", updatedAt = "")
            is app.familytreeatlas.core.model.Family -> r.copy(createdAt = "", updatedAt = "")
            is app.familytreeatlas.core.model.FamilyChild -> r.copy(createdAt = "", updatedAt = "")
            is app.familytreeatlas.core.model.Event -> r.copy(createdAt = "", updatedAt = "")
            is app.familytreeatlas.core.model.Place -> r.copy(createdAt = "", updatedAt = "")
            is app.familytreeatlas.core.model.Media -> r.copy(createdAt = "", updatedAt = "")
            is app.familytreeatlas.core.model.Note -> r.copy(createdAt = "", updatedAt = "")
            is app.familytreeatlas.core.model.Association -> r.copy(createdAt = "", updatedAt = "")
        }
    }.toList()

    @Test
    fun myHeritageGedcomRoundTripsThroughTheApp() = runBlocking {
        val first = importUri(asset("gedcom/myheritage.ged"))
        assertEquals(3, first.persons.size)

        val out = temp("export.ged")
        out.outputStream().use { c.exporter.writeGedcom(first, it) }
        val second = importUri(Uri.fromFile(out))

        assertEquals(first.essence(), second.essence())
    }

    @Test
    fun ftaZipKeepsPhotos() = runBlocking {
        // A tree with one person and a real photo stored by the app.
        val treeId = c.repository.createTree("Photo test").also { created += it }
        val editor = c.repository.editor(treeId)!!
        val png = temp("red.png")
        png.outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFF0000.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val stored = c.photos.import(Uri.fromFile(png))
        val person = editor.person("Ana", "Petrović")
        val media = editor.media(stored.fileName, stored.mimeType, stored.sha256, stored.width, stored.height, listOf(person.id))
        c.repository.save(treeId, listOf<Record>(person.copy(primaryPhotoId = media.id), media))
        val original = c.repository.current(treeId)!!

        val zip = temp("backup.fta.zip")
        zip.outputStream().use { c.exporter.writeFta(original, it) }
        c.photos.file(media).delete() // the photo must come from the zip
        val back = importUri(Uri.fromFile(zip))

        assertEquals(original.copy(tree = original.tree.copy(id = back.tree.id)).essence(), back.essence())
        assertTrue(c.photos.file(back.media.single()).exists())
        assertEquals(40, back.media.single().width)
    }

    @Test
    fun gedzipBringsItsPhotos() = runBlocking {
        val zip = temp("tree.zip")
        val png = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("gedcom.ged"))
            z.write("0 HEAD\n1 GEDC\n2 VERS 7.0\n0 @I1@ INDI\n1 NAME Sava /Savić/\n1 OBJE @O1@\n0 @O1@ OBJE\n1 FILE photos/sava.png\n2 FORM image/png\n0 TRLR\n".encodeToByteArray())
            z.putNextEntry(ZipEntry("photos/sava.png"))
            z.write(png)
        }
        val tree = importUri(Uri.fromFile(zip))
        val photo = TreeIndex(tree).primaryPhoto(tree.persons.single().id)
        assertNotNull(photo)
        assertEquals("image/png", photo!!.mimeType)
        assertTrue(c.photos.file(photo).exists())
    }

    @Test
    fun oldCyrillicFileAsksForEncoding() = runBlocking {
        val uri = asset("gedcom/windows-1251-no-char.ged")
        val inspection = c.importer.inspect(uri) as Inspection.Gedcom
        assertNull(inspection.charset)
        assertTrue(inspection.previews.getValue(GedcomCharset.CP1251).contains("Ђорђе Ђурић"))
        val tree = importUri(uri, GedcomCharset.CP1251)
        assertEquals("Ђурић", tree.persons.first().surname)
    }

    @Test
    fun editedTreeExportsEdits() = runBlocking {
        val first = importUri(asset("gedcom/gramps.ged"))
        val editor = c.repository.editor(first.tree.id)!!
        val pera = first.persons.first { it.givenNames == "Pera" }
        c.repository.save(first.tree.id, listOf(editor.touch(pera.copy(givenNames = "Petar"))))
        val edited = c.repository.current(first.tree.id)!!

        val out = temp("edited.ged")
        out.outputStream().use { c.exporter.writeGedcom(edited, it) }
        val text = out.readText()
        assertTrue(text.contains("1 NAME Petar /Perić/"))
        assertTrue("the kumstvo survives edits", text.contains("2 RELA Kuma"))
        val back = importUri(Uri.fromFile(out))
        assertEquals("Petar", back.persons.first { it.id == pera.id }.givenNames)
        val mara = back.persons.first { it.givenNames == "Mara" }
        assertEquals(listOf(pera.id), TreeIndex(back).associations(mara.id).map { it.associateId })
        assertEquals(edited.withRecords(emptyList()).essence().drop(3).size, back.essence().drop(3).size)
    }
}
