package app.familytreeatlas.core.gedcom

import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.DateQualifier
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.Pedigree
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.validate
import java.io.File
import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The files in spec/fixtures/gedcom (JVM only: reads files). Each must import with the right
 * facts, and import -> export -> import must give the identical tree (ROADMAP phase 2).
 */
class GedcomFixturesTest {
    private val dir = File("../spec/fixtures/gedcom")

    private fun load(name: String, charset: GedcomCharset? = null): Pair<String, GedcomImportResult> {
        val bytes = File(dir, name).readBytes()
        val detected = GedcomCharsets.detect(bytes).charset
        val text = GedcomCharsets.decode(bytes, charset ?: detected ?: error("$name: charset must be chosen"))
        return text to GedcomImport.import(text, name, now = "2026-11-28T10:15:00.000Z")
    }

    private fun check(name: String, charset: GedcomCharset? = null, facts: (TreeFile, TreeIndex) -> Unit) {
        val (text, result) = load(name, charset)
        val tree = result.tree
        facts(tree, TreeIndex(tree))
        assertEquals(emptyList(), validate(tree), "$name validates")
        val (a, b) = roundTrip(text)
        assertEquals(a, b, "$name: import -> export -> import is identical:\n" + differences(a, b).joinToString("\n"))
    }

    private fun TreeFile.person(given: String) = persons.first { it.givenNames == given }

    @Test
    fun myHeritage() = check("myheritage.ged") { t, i ->
        assertEquals(3, t.persons.size)
        val milan = t.person("Milan")
        val birth = i.birth(milan.id)!!
        assertEquals(DateQualifier.ABOUT to DateCalendar.JULIAN, birth.date?.qualifier to birth.date?.calendar)
        assertEquals(44.0128, i.places.getValue(birth.placeId!!).lat)
        assertEquals("Kovač", i.events(milan.id).first { it.type == EventType.OCCUPATION }.description)
        assertEquals("Education", i.events(milan.id).first { it.type == EventType.CUSTOM }.customType)
        assertEquals(milan to t.person("Jelena"), i.parents(t.person("Petar").id))
        // MyHeritage's married name is kept as is under NAME.
        assertTrue(t.person("Jelena").gedcom!!.extras.any { it.under == "NAME" && "_MARNM Petrović" in it.lines })
        assertEquals(2, t.places.size, "the same PLAC text is one place")
    }

    @Test
    fun ancestry() = check("ancestry.ged") { t, i ->
        assertEquals(4, t.persons.size)
        val dragan = t.person("Dragan")
        assertEquals(Pedigree.ADOPTED, t.familyChildren.first { it.childId == dragan.id }.pedigree)
        assertEquals("Usvojen nakon smrti roditelja u epidemiji.\nPodatak iz porodične priče.", i.notes(dragan.id).single().text)
        // Sources, repository and the unreachable photo stay as kept records.
        assertEquals(listOf("SUBM", "S1", "R1", "O1"), t.gedcomRecords.map { it.substringAfter("@").substringBefore("@") })
    }

    @Test
    fun familySearch() = check("familysearch.ged") { t, i ->
        val nikola = t.person("Nikola")
        assertEquals(EventType.BAPTISM, i.birth(nikola.id)?.type, "CHR counts as birth when birth is unknown")
        assertEquals("Nikolić", t.person("Ljubica").birthSurname)
        assertEquals("Đorđe", t.person("Đorđe").givenNames)
        val note = i.notes(nikola.id).single().text
        assertTrue(note.contains("koje neki programi koriste kod dugih beleški.\nDrugi red"), note)
        assertTrue(t.gedcomRecords.none { " NOTE" in it.lineSequence().first() }, "the shared note was used, not kept: ${t.gedcomRecords}")
        assertTrue(nikola.gedcom!!.extras.any { it.lines.startsWith("0 BAPL") }, "LDS ordinances are kept")
        assertEquals(DateQualifier.BETWEEN, i.events(t.families.single().id).single().date?.qualifier)
    }

    @Test
    fun gramps() = check("gramps.ged") { t, i ->
        val pera = t.person("Pera")
        assertEquals("Perica", pera.nickname)
        assertEquals("Slava", i.events(pera.id).first { it.type == EventType.CUSTOM }.customType)
        val ivana = t.person("Ivana")
        assertEquals(Pedigree.FOSTER, t.familyChildren.first { it.childId == ivana.id }.pedigree)
        assertEquals("Hraniteljka, @ email: ivana@primer.rs", i.notes(ivana.id).single().text)
        assertEquals(DateQualifier.FROM_TO, i.birth(ivana.id)?.date?.qualifier)
        // `ASSO` + `RELA Kuma` is a kumstvo now, not kept GEDCOM.
        val kum = i.associations(t.person("Mara").id).single()
        assertEquals(pera.id to AssociationRole.GODPARENT, kum.associateId to kum.role)
        assertEquals("Kuma", kum.gedcom?.value)
        assertTrue(t.person("Mara").gedcom!!.extras.none { it.lines.startsWith("0 ASSO") })
    }

    @Test
    fun gedcom7() {
        val (_, result) = load("gedcom7.ged")
        assertEquals("7.0", result.version)
        check("gedcom7.ged") { t, i ->
            val sava = t.person("Sava")
            assertEquals(Sex.X, sava.sex)
            assertEquals(DateCalendar.JULIAN, i.birth(sava.id)?.date?.calendar)
            assertEquals("Zabeleženo u porodičnoj Bibliji.", i.notes(sava.id).single().text)
            val link = t.familyChildren.single()
            assertEquals(Pedigree.ADOPTED, link.pedigree)
            assertTrue(link.gedcom!!.extras.any { it.under == "FAMC.PEDI" && "PHRASE Usvojen od ujaka" in it.lines })
            assertEquals(sava.id, t.families.single().partner1Id, "HUSB with PHRASE is still the partner")
        }
    }

    @Test
    fun anselLatin() = check("ansel.ged") { t, i ->
        assertEquals(listOf("Đorđe Đurić", "Žarko Šćekić"), t.persons.map { "${it.givenNames} ${it.surname}" })
        assertEquals("Čačak", i.places.values.single().name)
    }

    @Test
    fun windows1250NeedsAChoice() {
        assertNull(GedcomCharsets.detect(File(dir, "windows-1250-ansi.ged").readBytes()).charset)
        check("windows-1250-ansi.ged", GedcomCharset.CP1250) { t, _ ->
            assertEquals("Šćekić", t.person("Žarko").surname)
        }
    }

    @Test
    fun windows1251NeedsAChoice() {
        assertNull(GedcomCharsets.detect(File(dir, "windows-1251-no-char.ged").readBytes()).charset)
        check("windows-1251-no-char.ged", GedcomCharset.CP1251) { t, i ->
            assertEquals("Ђурић", t.person("Ђорђе").surname)
            assertEquals("Чачак", i.places.values.single().name)
        }
    }

    @Test
    fun utf16WithBom() = check("utf16.ged") { t, _ ->
        assertEquals("Шћекић", t.person("Жарко").surname)
    }

    @Test
    fun singleByteTablesMatchJava() {
        val tables = mapOf(
            "windows-1250" to GedcomCharset.CP1250, "windows-1251" to GedcomCharset.CP1251,
            "windows-1252" to GedcomCharset.CP1252, "IBM437" to GedcomCharset.CP437, "x-MacRoman" to GedcomCharset.MAC_ROMAN,
        )
        val all = ByteArray(256) { it.toByte() }
        for ((java, ours) in tables) {
            assertEquals(String(all, Charset.forName(java)), ours.decode(all), java)
        }
    }

    /** Records that differ between two trees, for readable failures. */
    private fun differences(a: TreeFile, b: TreeFile): List<String> {
        val out = mutableListOf<String>()
        if (a.tree != b.tree) out += "tree: ${a.tree} vs ${b.tree}"
        val ra = a.records.associateBy { it.id }
        val rb = b.records.associateBy { it.id }
        for (id in ra.keys + rb.keys) if (ra[id] != rb[id]) out += "  ${ra[id]}\n  ${rb[id]}"
        if (a.gedcomRecords != b.gedcomRecords) out += "gedcomRecords: ${a.gedcomRecords} vs ${b.gedcomRecords}"
        if (a.records.map { it.id }.toList() != b.records.map { it.id }.toList()) out += "record order differs"
        return out
    }
}
