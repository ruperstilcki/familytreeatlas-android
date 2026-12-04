package app.familytreeatlas.core.model

import app.familytreeatlas.core.model.IssueCode.DUPLICATE_ID
import app.familytreeatlas.core.model.IssueCode.DUPLICATE_LINK
import app.familytreeatlas.core.model.IssueCode.INVALID_DATE
import app.familytreeatlas.core.model.IssueCode.INVALID_VALUE
import app.familytreeatlas.core.model.IssueCode.MISSING_REFERENCE
import app.familytreeatlas.core.model.IssueCode.REFERENCE_TO_DELETED
import app.familytreeatlas.core.model.IssueCode.WRONG_REFERENCE_TYPE
import kotlin.test.Test
import kotlin.test.assertEquals

class ValidationTest {
    private val base = sampleTree()

    /** Validates and returns the issues as (recordId, field, code), which is what the tests care about. */
    private fun issues(tree: TreeFile) = validate(tree).map { Triple(it.recordId, it.field, it.code) }

    @Test
    fun sampleTreeIsValid() = assertEquals(emptyList(), validate(base))

    @Test
    fun duplicateIdsAcrossTypes() {
        val tree = base.copy(places = base.places + place("milan", "Duplikat"))
        assertEquals(listOf(Triple("milan", "id", DUPLICATE_ID)), issues(tree))
    }

    @Test
    fun missingAndWrongTypeReferences() {
        val tree = base.copy(
            families = listOf(family("fam", "milan", "nobody")),
            familyChildren = listOf(child("fc", "fam", "kragujevac")),
        )
        assertEquals(
            listOf(
                Triple("fam", "partner2Id", MISSING_REFERENCE),
                Triple("fc", "childId", WRONG_REFERENCE_TYPE),
            ),
            issues(tree),
        )
    }

    @Test
    fun kumReferences() {
        val tree = base.copy(
            associations = listOf(
                association("a1", "fam", "stevan"),
                association("a2", "petar", "nobody"),
                association("a3", "petar", "petar"),
                association("a4", "fam", "milan", AssociationRole.WEDDING_WITNESS),
            ),
        )
        assertEquals(
            listOf(
                Triple("a1", "ownerId", WRONG_REFERENCE_TYPE),
                Triple("a2", "associateId", MISSING_REFERENCE),
                Triple("a3", "associateId", INVALID_VALUE),
                Triple("a4", "associateId", INVALID_VALUE),
            ),
            issues(tree),
        )
    }

    @Test
    fun referenceToDeletedRecord() {
        val tree = base.copy(persons = base.persons.map { if (it.id == "petar") it.copy(deleted = true) else it })
        assertEquals(listOf(Triple("fc", "childId", REFERENCE_TO_DELETED), Triple("kum", "ownerId", REFERENCE_TO_DELETED)), issues(tree))
    }

    @Test
    fun deletedRecordsAreNotChecked() {
        val tree = base.copy(events = base.events + event("old", "nobody", EventType.BIRTH).copy(deleted = true))
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun eventOwnerMustMatchType() {
        val tree = base.copy(
            events = listOf(
                event("m", "milan", EventType.MARRIAGE), // marriage belongs to a family
                event("b", "fam", EventType.BIRTH), // birth belongs to a person
                event("c1", "fam", EventType.CUSTOM).copy(customType = "Slava"), // custom: either is fine
                event("c2", "milan", EventType.CUSTOM), // but needs a name
            ),
        )
        assertEquals(
            listOf(
                Triple("m", "ownerId", WRONG_REFERENCE_TYPE),
                Triple("b", "ownerId", WRONG_REFERENCE_TYPE),
                Triple("c2", "customType", INVALID_VALUE),
            ),
            issues(tree),
        )
    }

    @Test
    fun invalidDate() {
        val tree = base.copy(
            events = listOf(event("b", "milan", EventType.BIRTH, GenDate(year = 1890, month = 2, day = 30))),
            notes = base.notes.map { it.copy(date = GenDate(year = 1937, month = 13)) },
        )
        assertEquals(listOf(Triple("b", "date", INVALID_DATE), Triple("note", "date", INVALID_DATE)), issues(tree))
    }

    @Test
    fun familyStructure() {
        val tree = base.copy(
            families = listOf(family("fam", "milan", "milan")),
            familyChildren = listOf(child("fc1", "fam", "petar"), child("fc2", "fam", "petar"), child("fc3", "fam", "milan")),
        )
        assertEquals(
            listOf(
                Triple("fam", "partner2Id", INVALID_VALUE),
                Triple("fc2", "childId", DUPLICATE_LINK),
                Triple("fc3", "childId", INVALID_VALUE),
            ),
            issues(tree),
        )
    }

    @Test
    fun placeAndMediaValues() {
        val tree = base.copy(
            places = listOf(place("kragujevac", "Kragujevac").copy(lat = 95.0, lng = 20.0), place("x", "X").copy(lat = 1.0)),
            media = listOf(base.media.single().copy(sha256 = "ABC", width = 0, personIds = listOf("fam"))),
        )
        assertEquals(
            listOf(
                Triple("kragujevac", "lat", INVALID_VALUE),
                Triple("x", "lat", INVALID_VALUE),
                Triple("photo", "sha256", INVALID_VALUE),
                Triple("photo", "width", INVALID_VALUE),
                Triple("photo", "personIds", WRONG_REFERENCE_TYPE),
            ),
            issues(tree),
        )
    }

    @Test
    fun homePersonAndNoteOwner() {
        val tree = base.copy(
            tree = base.tree.copy(homePersonId = "fam"),
            notes = listOf(Note(id = "n", createdAt = T0, updatedAt = T0, ownerId = "nobody", text = "?")),
        )
        assertEquals(
            listOf(
                Triple("tree", "homePersonId", WRONG_REFERENCE_TYPE),
                Triple("n", "ownerId", MISSING_REFERENCE),
            ),
            issues(tree),
        )
    }
}
