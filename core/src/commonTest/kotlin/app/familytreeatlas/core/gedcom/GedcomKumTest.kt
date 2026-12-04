package app.familytreeatlas.core.gedcom

import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.sampleTree
import app.familytreeatlas.core.model.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val NOW = "2026-11-28T10:15:00.000Z"

/** Kumovi as GEDCOM `ASSO` (SPEC §8.1). */
class GedcomKumTest {
    private fun import(text: String): TreeFile = GedcomImport.import(text.trimIndent(), "Test", now = NOW).tree

    private fun TreeFile.byName(given: String) = persons.single { it.givenNames == given }.id

    @Test
    fun kumoviAreWrittenAsAssoAndReadBack() {
        val tree = sampleTree()
        val out = GedcomExport.export(tree, "test", now = NOW).replace("\r\n", "\n")
        val lines = out.lines()
        // Petar's kršteni kum keeps the original RELA text; the wedding kum gets the default.
        val godparent = lines.indexOf("2 RELA Kum")
        assertTrue(godparent > 0 && lines[godparent - 1].startsWith("1 ASSO @"), out)
        assertEquals("2 _FTA_ID kum", lines[godparent + 1])
        val witness = lines.indexOf("2 RELA Witness")
        assertTrue(witness > 0 && lines[witness - 1].startsWith("1 ASSO @"), out)
        assertTrue(lines.subList(0, witness).last { it.startsWith("0 ") }.endsWith(" FAM"), "the wedding kum is on the couple")

        val back = GedcomImport.import(out, "x", now = NOW).tree
        assertEquals(
            tree.associations.map { listOf(it.id, it.ownerId, it.associateId, it.role) },
            back.associations.sortedBy { it.id != "kum" }.map { listOf(it.id, it.ownerId, it.associateId, it.role) },
        )
        assertEquals("Kum", back.associations.single { it.id == "kum" }.gedcom?.value)
        assertEquals(emptyList(), validate(back))
    }

    @Test
    fun relaNamesTheKumInLatinOrCyrillic() {
        val tree = import(
            """
            0 HEAD
            1 GEDC
            2 VERS 5.5.1
            0 @I1@ INDI
            1 NAME Ana /Perić/
            1 ASSO @I2@
            2 RELA Kuma
            1 ASSO @I3@
            2 RELA Кум
            2 NOTE na krštenju u Nišu
            1 ASSO @I4@
            2 RELA Friend
            1 ASSO @I3@
            2 RELA Venčani kum
            1 FAMS @F1@
            0 @I2@ INDI
            1 NAME Mara /Perić/
            1 SEX F
            0 @I3@ INDI
            1 NAME Jovan /Ilić/
            1 SEX M
            0 @I4@ INDI
            1 NAME Iva /Ilić/
            0 @I5@ INDI
            1 NAME Pera /Perić/
            1 FAMS @F1@
            0 @F1@ FAM
            1 HUSB @I5@
            1 WIFE @I1@
            1 ASSO @I3@
            2 RELA Kum
            0 TRLR
            """,
        )
        val index = TreeIndex(tree)
        val ana = tree.byName("Ana")
        assertEquals(
            listOf(tree.byName("Mara"), tree.byName("Jovan")),
            index.associations(ana).filter { it.role == AssociationRole.GODPARENT }.map { it.associateId },
        )
        val couple = tree.families.single().id
        assertEquals(listOf(tree.byName("Jovan")), index.associations(couple).map { it.associateId })
        assertEquals(AssociationRole.WEDDING_WITNESS, index.associations(couple).single().role)

        // A friend, and a wedding kum named on a person, are not godparents: they stay as GEDCOM.
        val extras = tree.persons.single { it.id == ana }.gedcom!!.extras.map { it.lines }
        assertTrue(extras.any { "RELA Friend" in it }, extras.toString())
        assertTrue(extras.any { "RELA Venčani kum" in it }, extras.toString())
        assertEquals(2, extras.count { it.startsWith("0 ASSO") })

        val jovan = index.associations(ana).single { it.associateId == tree.byName("Jovan") }
        assertTrue(jovan.gedcom!!.extras.single().lines.startsWith("0 NOTE na krštenju"), "what is under ASSO is kept")
        val out = GedcomExport.export(tree, "test", now = NOW)
        assertTrue("2 RELA Кум\r\n2 _FTA_ID ${jovan.id}\r\n2 NOTE na krštenju u Nišu" in out, out)
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun gedcom7KumoviOnBaptismAndWedding() {
        val tree = import(
            """
            0 HEAD
            1 GEDC
            2 VERS 7.0
            0 @I1@ INDI
            1 NAME Ana /Perić/
            1 BAPM
            2 DATE 1 MAY 1990
            2 ASSO @I2@
            3 ROLE GODP
            1 ASSO @I3@
            2 ROLE WITN
            0 @I2@ INDI
            1 NAME Mara /Perić/
            0 @I3@ INDI
            1 NAME Jovan /Ilić/
            0 @I4@ INDI
            1 NAME Pera /Perić/
            0 @F1@ FAM
            1 HUSB @I4@
            1 WIFE @I1@
            1 MARR
            2 ASSO @I3@
            3 ROLE OTHER
            4 PHRASE Venčani kum
            0 TRLR
            """,
        )
        val index = TreeIndex(tree)
        val ana = tree.byName("Ana")
        assertEquals(listOf(tree.byName("Mara")), index.associations(ana).map { it.associateId })
        val wedding = index.associations(tree.families.single().id).single()
        assertEquals(tree.byName("Jovan") to AssociationRole.WEDDING_WITNESS, wedding.associateId to wedding.role)
        assertEquals("Venčani kum", wedding.gedcom?.value)
        assertFalse(index.events(ana).single().gedcom?.extras.orEmpty().any { "ASSO" in it.lines }, "the kum left the baptism")
        assertTrue(tree.persons.single { it.id == ana }.gedcom!!.extras.any { "ROLE WITN" in it.lines }, "a witness on a person is kept")
    }

    @Test
    fun assoToAMissingPersonIsKept() {
        val tree = import(
            """
            0 HEAD
            1 GEDC
            2 VERS 5.5.1
            0 @I1@ INDI
            1 NAME Ana /Perić/
            1 ASSO @I9@
            2 RELA Kum
            0 TRLR
            """,
        )
        assertEquals(emptyList(), tree.associations)
        assertTrue(tree.persons.single().gedcom!!.extras.any { "ASSO @I9@" in it.lines })
    }
}
