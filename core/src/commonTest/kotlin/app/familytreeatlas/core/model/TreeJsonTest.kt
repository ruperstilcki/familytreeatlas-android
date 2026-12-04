package app.familytreeatlas.core.model

import app.familytreeatlas.core.FORMAT_VERSION
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TreeJsonTest {
    @Test
    fun roundTripKeepsEverything() {
        val tree = sampleTree()
        assertEquals(tree, TreeJson.decode(TreeJson.encode(tree)))
    }

    @Test
    fun roundTripKeepsTombstones() {
        val tree = sampleTree().let { it.copy(persons = it.persons + person("gone").copy(deleted = true, mergedFrom = listOf("x"))) }
        assertEquals(tree, TreeJson.decode(TreeJson.encode(tree)))
    }

    @Test
    fun writesFormatVersionAndUsesSpecNames() {
        val json = TreeJson.encode(sampleTree())
        assertTrue("\"formatVersion\": $FORMAT_VERSION" in json, json)
        assertTrue("\"familyChildren\"" in json)
        assertTrue("\"calendar\": \"JULIAN\"" in json)
        assertTrue("\"qualifier\": \"ABOUT\"" in json)
        assertTrue("\"sex\": \"M\"" in json)
    }

    @Test
    fun leavesOutNullsAndDefaults() {
        val json = TreeJson.encode(TreeFile(tree = Tree("t", "T"), persons = listOf(person("p"))))
        assertFalse("null" in json, json)
        assertFalse("\"deleted\"" in json, json)
        assertFalse("\"mergedFrom\"" in json, json)
        assertFalse("\"graveHidden\"" in json, json)
    }

    @Test
    fun keepsAHiddenGrave() {
        val tree = TreeFile(tree = Tree("t", "T"), persons = listOf(person("p").copy(graveHidden = true)))
        val json = TreeJson.encode(tree)
        assertTrue("\"graveHidden\": true" in json, json)
        assertEquals(tree, TreeJson.decode(json))
    }

    @Test
    fun readsSpecExample() {
        // SPEC §5.3, with full IDs and the timestamps the example leaves out.
        val text = """
            {
              "formatVersion": 1,
              "tree": { "id": "b1e0", "name": "Petrovići", "homePersonId": "3f2c" },
              "persons": [{
                "id": "3f2c", "createdAt": "$T0", "updatedAt": "2026-11-28T10:15:00Z", "deleted": false,
                "givenNames": "Milan", "surname": "Petrović", "birthSurname": null,
                "sex": "M", "living": false, "contributor": "a7d1"
              }],
              "families": [{ "id": "9c4e", "createdAt": "$T0", "updatedAt": "$T0", "partner1Id": "3f2c", "partner2Id": "d8a0", "type": "MARRIED" }],
              "familyChildren": [{ "id": "51bb", "createdAt": "$T0", "updatedAt": "$T0", "familyId": "9c4e", "childId": "e2f3", "pedigree": "BIRTH" }],
              "events": [{
                "id": "77aa", "createdAt": "$T0", "updatedAt": "$T0", "ownerId": "3f2c", "type": "BIRTH", "placeId": "p001",
                "date": { "qualifier": "ABOUT", "year": 1890, "calendar": "JULIAN", "text": "ABT @#DJULIAN@ 1890" }
              }],
              "places": [], "media": [], "notes": []
            }
        """.trimIndent()
        val tree = TreeJson.decode(text)
        assertEquals("Milan", tree.persons.single().givenNames)
        assertEquals(false, tree.persons.single().living)
        assertEquals(DateCalendar.JULIAN, tree.events.single().date?.calendar)
        assertEquals(emptyList(), tree.contributors)
    }

    @Test
    fun ignoresUnknownFields() {
        val tree = TreeJson.decode("""{ "formatVersion": 1, "tree": { "id": "t", "name": "T", "future": 1 }, "extra": [] }""")
        assertEquals("T", tree.tree.name)
    }

    @Test
    fun refusesNewerFormat() {
        val e = assertFailsWith<UnsupportedFormatVersionException> {
            TreeJson.decode("""{ "formatVersion": ${FORMAT_VERSION + 1}, "tree": { "id": "t", "name": "T" } }""")
        }
        assertEquals(FORMAT_VERSION + 1, e.version)
    }

    @Test
    fun rejectsBrokenFiles() {
        assertFailsWith<TreeFormatException> { TreeJson.decode("not json") }
        assertFailsWith<TreeFormatException> { TreeJson.decode("[]") }
        assertFailsWith<TreeFormatException> { TreeJson.decode("""{ "tree": { "id": "t", "name": "T" } }""") }
        assertFailsWith<TreeFormatException> { TreeJson.decode("""{ "formatVersion": 1 }""") }
        assertFailsWith<TreeFormatException> {
            TreeJson.decode("""{ "formatVersion": 1, "tree": { "id": "t", "name": "T" }, "persons": [{ "id": "p", "createdAt": "x", "updatedAt": "x", "sex": "Q" }] }""")
        }
    }
}
