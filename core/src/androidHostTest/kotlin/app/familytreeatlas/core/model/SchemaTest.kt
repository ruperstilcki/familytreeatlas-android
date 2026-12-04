package app.familytreeatlas.core.model

import com.networknt.schema.InputFormat
import com.networknt.schema.SchemaRegistry
import com.networknt.schema.SpecificationVersion
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Keeps spec/schema/tree.schema.json and the serializer in agreement (JVM only: needs a validator). */
class SchemaTest {
    private val schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
        .getSchema(File("../spec/schema/tree.schema.json").readText(), InputFormat.JSON)

    private fun errors(json: String) = schema.validate(json, InputFormat.JSON).map { "${it.instanceLocation}: ${it.message}" }

    @Test
    fun sampleTreeMatchesSchema() {
        assertEquals(emptyList(), errors(TreeJson.encode(sampleTree())))
    }

    @Test
    fun everyOptionalFieldMatchesSchema() {
        val base = sampleTree()
        val full = base.copy(
            persons = base.persons + person("x").copy(
                deleted = true, contributor = "user-a", mergedFrom = listOf("y"), nickname = "Mile", living = true,
            ),
            families = base.families + family("f2", type = FamilyType.PARTNERS),
            familyChildren = base.familyChildren + child("fc2", "f2", "x", Pedigree.ADOPTED),
            events = base.events + event(
                "e2", "x", EventType.CUSTOM,
                GenDate(DateQualifier.BETWEEN, 1880, 1, 2, 1885, 3, 4, DateCalendar.JULIAN, "BET 1880 AND 1885"),
            ).copy(customType = "Slava", description = "Sveti Nikola", isAlternative = true),
            places = base.places + place("p2", "Topola").copy(
                municipality = "Topola", district = "Šumadijski", historicalNames = listOf("Topola (stara)"),
            ),
            media = base.media.map { it.copy(caption = "Milan, 1920.") },
            notes = base.notes.map { it.copy(date = GenDate(DateQualifier.ABOUT, year = 1937, text = "oko 1937")) },
            associations = base.associations + association("a2", "x", "petar").copy(
                deleted = true,
                gedcom = GedcomData(value = "Kuma", extras = listOf(GedcomExtra(lines = "0 NOTE na krštenju"))),
            ),
        )
        assertEquals(emptyList(), errors(TreeJson.encode(full)))
    }

    @Test
    fun gedcomImportMatchesSchema() {
        for (name in listOf("myheritage.ged", "ancestry.ged", "familysearch.ged", "gedcom7.ged")) {
            val text = File("../spec/fixtures/gedcom/$name").readText()
            val tree = app.familytreeatlas.core.gedcom.GedcomImport.import(text, name).tree
            assertEquals(emptyList(), errors(TreeJson.encode(tree)), name)
        }
    }

    @Test
    fun schemaIsStrict() {
        // If these passed, the schema would not be checking anything.
        val ok = TreeJson.encode(sampleTree())
        assertTrue(errors(ok.replace("\"givenNames\"", "\"givenName\"")).isNotEmpty(), "unknown field")
        assertTrue(errors(ok.replace(T0, "2026-11-28T10:15:00Z")).isNotEmpty(), "timestamp without millis")
        assertTrue(errors(ok.replace("\"sex\": \"M\"", "\"sex\": \"male\"")).isNotEmpty(), "bad enum")
        assertTrue(errors(ok.replace("\"formatVersion\": 1", "\"formatVersion\": 2")).isNotEmpty(), "other version")
    }
}
