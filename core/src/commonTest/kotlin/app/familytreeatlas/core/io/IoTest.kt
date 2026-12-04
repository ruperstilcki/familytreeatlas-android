package app.familytreeatlas.core.io

import app.familytreeatlas.core.model.TreeFormatException
import app.familytreeatlas.core.model.UnsupportedFormatVersionException
import app.familytreeatlas.core.model.sampleTree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FtaPackageTest {
    @Test
    fun manifestRoundTrip() {
        val m = FtaManifest(appVersion = "0.1.0", exportedAt = "2026-11-28T10:15:00.000Z", treeId = "t", contributor = "u")
        assertEquals(m, FtaPackage.readManifest(FtaPackage.manifest(m)))
        assertEquals(true, "\"formatVersion\": 1" in FtaPackage.manifest(m))
    }

    @Test
    fun refusesNewerAndBrokenManifests() {
        assertFailsWith<UnsupportedFormatVersionException> {
            FtaPackage.readManifest("""{"formatVersion": 99, "appVersion": "9", "exportedAt": "x", "treeId": "t"}""")
        }
        assertFailsWith<TreeFormatException> { FtaPackage.readManifest("{}") }
        assertFailsWith<TreeFormatException> { FtaPackage.readManifest("nope") }
    }

    @Test
    fun mediaEntryNames() {
        val sha = "a".repeat(64)
        assertEquals(sha, FtaPackage.shaOf("media/$sha.jpg"))
        assertNull(FtaPackage.shaOf("media/photo.jpg"))
        assertNull(FtaPackage.shaOf("../media/$sha.jpg"))
    }
}

class CsvExportTest {
    private val headers = CsvHeaders("ID", "Given", "Surname", "Born", "Nick", "Sex", "BirthDate", "BirthPlace", "DeathDate", "DeathPlace", "P1", "P2", "Partners")

    @Test
    fun onePersonPerRowWithRelatives() {
        val csv = CsvExport.persons(sampleTree(), headers, { it.name }, { it?.year?.toString().orEmpty() }, { it?.name.orEmpty() })
        val lines = csv.split("\r\n").filter { it.isNotEmpty() }
        assertEquals(5, lines.size)
        assertEquals("ID,Given,Surname,Born,Nick,Sex,BirthDate,BirthPlace,DeathDate,DeathPlace,P1,P2,Partners", lines[0])
        assertEquals("milan,Milan,Petrović,,,M,1890,Kragujevac,,,,,Jelena Petrović", lines[1])
        assertEquals("petar,Petar,Petrović,,,M,,,,,Milan Petrović,Jelena Petrović,", lines[3])
    }

    @Test
    fun quoting() {
        assertEquals("plain", CsvExport.quote("plain"))
        assertEquals("\"a, b\"", CsvExport.quote("a, b"))
        assertEquals("\"say \"\"hi\"\"\"", CsvExport.quote("say \"hi\""))
        assertEquals("\"two\nlines\"", CsvExport.quote("two\nlines"))
        assertEquals("'=SUM(A1)", CsvExport.quote("=SUM(A1)"))
    }
}
