package app.familytreeatlas.core.gedcom

import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Note
import app.familytreeatlas.core.model.Pedigree
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.sampleTree
import app.familytreeatlas.core.model.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NOW = "2026-11-28T10:15:00.000Z"

/** Import, export, import again: the two imports must be identical (ROADMAP phase 2). */
internal fun roundTrip(text: String, resolver: MediaResolver? = null): Pair<TreeFile, TreeFile> {
    val first = GedcomImport.import(text, "Test", media = resolver, now = NOW).tree
    val exported = GedcomExport.export(first, "test", now = NOW)
    val second = GedcomImport.import(exported, "Test", media = resolver, now = NOW).tree
    // A second export must not drift either.
    assertEquals(exported, GedcomExport.export(second, "test", now = NOW), "export is stable")
    return first to second
}

class GedcomLinesTest {
    @Test
    fun joinsContinuationLines() {
        val r = GedcomLines.parse("0 @N1@ NOTE First part, \r\n1 CONC second part\r\n1 CONT Next line\r\n0 TRLR\r\n")
        assertEquals("First part, second part\nNext line", r.records[0].value)
        assertEquals("N1", r.records[0].xref)
        assertEquals(emptyList(), r.warnings)
    }

    @Test
    fun readsPointersEscapesAndIndentedLines() {
        val r = GedcomLines.parse("0 @I1@ INDI\n  1 FAMS @F1@\n  1 NOTE mail: ana@@primer.rs\n1 _X @VOID@\n")
        val indi = r.records.single()
        assertEquals("F1", indi.child("FAMS")?.pointer)
        assertEquals("mail: ana@primer.rs", indi.valueOf("NOTE"))
        assertNull(indi.child("_X")?.pointer)
    }

    @Test
    fun badLinesAreWarnedNotFatal() {
        val r = GedcomLines.parse("0 HEAD\nnonsense\n3 TOODEEP x\n0 TRLR\n")
        assertEquals(2, r.records.size)
        assertEquals(2, r.warnings.size, r.warnings.toString())
    }

    @Test
    fun writerSplitsLongAndMultilineValues() {
        val long = "word ".repeat(100).trim() + "\nsecond line"
        val text = GedcomLines.write(listOf(GedcomNode("NOTE", long))).toString()
        assertTrue(text.lines().all { it.length < 255 }, text)
        assertTrue(text.contains("1 CONC "))
        assertTrue(text.contains("1 CONT second line"))
        assertEquals(long, GedcomLines.parse(text).records.single().value)
    }

    @Test
    fun leadingAtIsEscapedButCalendarEscapesAreNot() {
        val text = GedcomLines.write(listOf(GedcomNode("NOTE", "@home"), GedcomNode("DATE", "@#DJULIAN@ 1890"))).toString()
        assertEquals("0 NOTE @@home\n0 DATE @#DJULIAN@ 1890\n", text)
    }
}

class GedcomCharsetTest {
    @Test
    fun tablesHave128Characters() {
        listOf(CharTables.CP1250, CharTables.CP1251, CharTables.CP1252, CharTables.CP437, CharTables.MAC_ROMAN)
            .forEach { assertEquals(128, it.length) }
        assertEquals(0, CharTables.COMPOSE.length % 3)
    }

    @Test
    fun singleByteDecoding() {
        // "Čačak" in Windows-1250, "Ђурић" in Windows-1251
        assertEquals("Čačak", GedcomCharset.CP1250.decode(byteArrayOf(0xC8.toByte(), 0x61, 0xE8.toByte(), 0x61, 0x6B)))
        assertEquals("Ђурић", GedcomCharset.CP1251.decode(byteArrayOf(0x80.toByte(), 0xF3.toByte(), 0xF0.toByte(), 0xE8.toByte(), 0x9E.toByte())))
    }

    @Test
    fun anselMovesAndComposesDiacritics() {
        // ANSEL: Đ = A3, combining acute E2 before c, caron E9 before C
        val bytes = byteArrayOf(0xA3.toByte(), 0x75, 0x72, 0x69, 0xE2.toByte(), 0x63, 0x20, 0xE9.toByte(), 0x43, 0x61)
        assertEquals("Đurić Ča", GedcomCharset.ANSEL.decode(bytes))
    }

    @Test
    fun detection() {
        fun detect(text: String) = GedcomCharsets.detect(text.encodeToByteArray()).charset
        assertEquals(GedcomCharset.UTF8, detect("0 HEAD\n1 CHAR UTF-8\n0 @I1@ INDI\n1 NAME Ђурић\n"))
        assertEquals(GedcomCharset.ASCII, detect("0 HEAD\n1 CHAR ANSI\n0 TRLR\n"))
        assertEquals(GedcomCharset.ANSEL, detect("0 HEAD\n1 CHAR ANSEL\n0 TRLR\n"))
        assertEquals(GedcomCharset.UTF8, detect("0 HEAD\n1 GEDC\n2 VERS 7.0\n0 @I1@ INDI\n1 NAME Ђурић\n"))
        // ANSI with high bytes, and no CHAR at all: the user has to choose.
        assertNull(GedcomCharsets.detect(byteArrayOf(*"0 HEAD\n1 CHAR ANSI\n1 NOTE ".encodeToByteArray(), 0xC8.toByte())).charset)
        assertNull(GedcomCharsets.detect(byteArrayOf(*"0 HEAD\n1 NOTE ".encodeToByteArray(), 0xC8.toByte())).charset)
        // CHAR UTF-8 that is not UTF-8 is not trusted either.
        assertNull(GedcomCharsets.detect(byteArrayOf(*"0 HEAD\n1 CHAR UTF-8\n1 NOTE ".encodeToByteArray(), 0xC8.toByte(), 0x41)).charset)
    }
}

class GedcomImportTest {
    private val sample = """
        0 HEAD
        1 GEDC
        2 VERS 5.5.1
        1 CHAR UTF-8
        0 @I1@ INDI
        1 NAME Milan /Petrović/
        2 NPFX dr
        1 SEX M
        1 BIRT
        2 DATE ABT @#DJULIAN@ 1890
        2 PLAC Topola, , Šumadijski, Srbija
        3 MAP
        4 LATI N44.25
        4 LONG E20.68
        2 SOUR @S1@
        1 CHR
        2 DATE 1890
        1 EDUC Gimnazija
        1 _UID ABC
        1 FAMS @F1@
        0 @I2@ INDI
        1 NAME Jelena /Petrović/
        1 NAME Jelena /Jovanović/
        2 TYPE maiden
        1 SEX F
        1 FAMS @F1@
        0 @I3@ INDI
        1 NAME Ana /Petrović/
        1 FAMC @F1@
        2 PEDI adopted
        0 @F1@ FAM
        1 HUSB @I1@
        1 WIFE @I2@
        1 CHIL @I3@
        1 MARR
        2 DATE 6 MAY 1912
        0 @S1@ SOUR
        1 TITL Matična knjiga
        0 TRLR
    """.trimIndent()

    @Test
    fun mapsPeopleFamiliesAndEvents() {
        val tree = GedcomImport.import(sample, "Test", now = NOW).tree
        val index = TreeIndex(tree)
        val byName = tree.persons.associateBy { it.givenNames }
        val milan = byName.getValue("Milan")
        assertEquals("Petrović", milan.surname)
        assertEquals(Sex.M, milan.sex)
        assertEquals("Jovanović", byName.getValue("Jelena").birthSurname)
        assertEquals(milan to byName["Jelena"], index.parents(byName.getValue("Ana").id))
        assertEquals(Pedigree.ADOPTED, tree.familyChildren.single().pedigree)
        assertEquals(FamilyType.MARRIED, tree.families.single().type)

        val birth = index.birth(milan.id)!!
        assertEquals(DateCalendar.JULIAN, birth.date?.calendar)
        val place = index.places.getValue(birth.placeId!!)
        assertEquals(listOf("Topola", null, "Šumadijski", "Srbija"), listOf(place.name, place.municipality, place.district, place.country))
        assertEquals(44.25, place.lat)
        assertEquals(EventType.BAPTISM, index.events(milan.id).first { it.gedcom?.tag == "CHR" }.type)
        val educ = index.events(milan.id).first { it.type == EventType.CUSTOM }
        assertEquals("Education" to "Gimnazija", educ.customType to educ.description)
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun keepsWhatTheModelDoesNotKnow() {
        val first = GedcomImport.import(sample, "Test", now = NOW).tree
        val out = GedcomExport.export(first, "test", now = NOW)
        for (kept in listOf("2 NPFX dr", "2 SOUR @S1@", "1 _UID ABC", "0 @S1@ SOUR", "1 TITL Matična knjiga", "1 CHR", "1 EDUC Gimnazija")) {
            assertTrue(out.contains(kept), "missing $kept in:\n$out")
        }
        assertTrue(out.contains("2 PLAC Topola, , Šumadijski, Srbija"), out)
    }

    @Test
    fun roundTripIsIdentical() {
        val (a, b) = roundTrip(sample)
        assertEquals(a, b)
    }

    @Test
    fun hiddenGraveSurvivesRoundTrip() {
        val tree = sampleTree().let { t -> t.copy(persons = t.persons.map { if (it.id == "jelena") it.copy(graveHidden = true) else it }) }
        val exported = GedcomExport.export(tree, "test", now = NOW)
        assertEquals(1, exported.lines().count { it.trim() == "1 _FTA_GRAVE_HIDDEN Y" })
        val back = GedcomImport.import(exported, "x", now = NOW).tree
        assertEquals(listOf("jelena"), back.persons.filter { it.graveHidden }.map { it.id })
    }

    @Test
    fun datedNoteShowsItsDateInOtherPrograms() {
        val house = Note(id = "house", createdAt = NOW, updatedAt = NOW, ownerId = "milan", text = "Napravio kuću.\nU Topoli.", date = GenDate(year = 1937))
        val moved = house.copy(id = "moved", text = "Preselio se.", date = GenDate(year = 1912, month = 5, day = 6, calendar = DateCalendar.JULIAN))
        val tree = sampleTree().let { it.copy(notes = it.notes + house + moved) }
        val exported = GedcomExport.export(tree, "test", now = NOW)
        // GEDCOM notes have no date: it goes in front of the text, and _FTA_DATE takes it off again.
        assertTrue("1 NOTE 1937: Napravio kuću.\r\n2 CONT U Topoli.\r\n2 _FTA_ID house\r\n2 _FTA_DATE 1937\r\n" in exported, exported)
        assertTrue("1 NOTE @#DJULIAN@ 6 MAY 1912: Preselio se.\r\n2 _FTA_ID moved\r\n2 _FTA_DATE @#DJULIAN@ 6 MAY 1912\r\n" in exported, exported)
        assertTrue("1 NOTE Iz priče deda-Petra.\r\n2 _FTA_ID note\r\n" in exported, exported)

        val back = GedcomImport.import(exported, "x", now = NOW).tree
        assertEquals(tree.notes.map { it.copy(date = it.date?.copy(text = null)) }, back.notes.map { it.copy(date = it.date?.copy(text = null)) })
        fun noteLines(ged: String) = ged.lines().filter { it.startsWith("1 NOTE") || it.startsWith("2 CONT") || it.startsWith("2 _FTA_DATE") }
        assertEquals(noteLines(exported), noteLines(GedcomExport.export(back, "test", now = NOW)), "the date is not written twice")

        // Text changed in another program: the date stays, the text is kept as it is.
        val edited = GedcomImport.import(exported.replace("1 NOTE 1937: Napravio", "1 NOTE Godine 1937. napravio"), "x", now = NOW).tree
        val note = edited.notes.single { it.id == "house" }
        assertEquals("Godine 1937. napravio kuću.\nU Topoli." to 1937, note.text to note.date?.year)
    }

    @Test
    fun appMadeTreeSurvivesRoundTrip() {
        val tree = sampleTree()
        val resolver = MediaResolver { path ->
            tree.media.firstOrNull { path.endsWith(it.sha256 + ".jpg") }?.let { ResolvedMedia(it.sha256, it.mimeType, it.width, it.height) }
        }
        val exported = GedcomExport.export(tree, "test", now = NOW)
        val back = GedcomImport.import(exported, "x", media = resolver, now = NOW).tree
        // Timestamps and kept-GEDCOM bookkeeping differ; the family history must not.
        // GEDCOM groups events by owner, so compare in ID order.
        fun TreeFile.essence() = copy(
            persons = persons.map { it.copy(createdAt = "", updatedAt = "", contributor = null, gedcom = null) }.sortedBy { it.id },
            families = families.map { it.copy(createdAt = "", updatedAt = "", contributor = null, gedcom = null) }.sortedBy { it.id },
            familyChildren = familyChildren.map { it.copy(createdAt = "", updatedAt = "", contributor = null, gedcom = null) }.sortedBy { it.id },
            events = events.map { it.copy(createdAt = "", updatedAt = "", contributor = null, gedcom = null, date = it.date?.copy(text = null)) }.sortedBy { it.id },
            places = places.map { it.copy(createdAt = "", updatedAt = "", contributor = null, gedcom = null) }.sortedBy { it.id },
            media = media.map { it.copy(createdAt = "", updatedAt = "", contributor = null, gedcom = null) }.sortedBy { it.id },
            notes = notes.map { it.copy(createdAt = "", updatedAt = "", contributor = null, gedcom = null, date = it.date?.copy(text = null)) }.sortedBy { it.id },
            associations = associations.map { it.copy(createdAt = "", updatedAt = "", contributor = null, gedcom = null) }.sortedBy { it.id },
            contributors = emptyList(),
        )
        assertEquals(tree.essence(), back.essence())
    }

    @Test
    fun nameAndPlaceParts() {
        assertEquals("Milan" to "Petrović", GedcomImport.nameParts("Milan /Petrović/"))
        assertEquals("Milan Jr." to "Petrović", GedcomImport.nameParts("Milan /Petrović/ Jr."))
        assertEquals("Milan" to null, GedcomImport.nameParts("Milan"))
        assertEquals(null to "Petrović", GedcomImport.nameParts("/Petrović/"))
        assertEquals(listOf("A", null, null, null), GedcomImport.placeParts("A"))
        assertEquals(listOf("A", null, null, "D"), GedcomImport.placeParts("A, D"))
        assertEquals(listOf("A", "B, C", "D", "E"), GedcomImport.placeParts("A, B, C, D, E"))
    }
}
