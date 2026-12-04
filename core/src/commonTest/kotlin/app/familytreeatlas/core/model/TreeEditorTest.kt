package app.familytreeatlas.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TreeEditorTest {
    private var tree = TreeFile(tree = Tree("t", "Test"))
    private val editor get() = TreeEditor(tree, contributor = "me", now = { T0 })
    private val index get() = TreeIndex(tree)

    private fun apply(records: List<Record>) { tree = tree.withRecords(records) }

    private fun add(given: String, sex: Sex = Sex.U): Person = editor.person(given, "Petrović", sex).also { apply(listOf(it)) }

    private fun parent(childId: String, given: String, sex: Sex): Person =
        editor.person(given, "Petrović", sex).also { apply(editor.addParent(childId, it)) }

    @Test
    fun buildsThreeGenerations() {
        val me = add("Ana", Sex.F)
        val dad = parent(me.id, "Milan", Sex.M)
        val mom = parent(me.id, "Jelena", Sex.F)
        val grandpa = parent(dad.id, "Petar", Sex.M)
        val grandma = parent(dad.id, "Milica", Sex.F)

        assertEquals(dad to mom, index.parents(me.id))
        assertEquals(grandpa to grandma, index.parents(dad.id))
        assertEquals(listOf(me), index.childrenOf(dad.id))
        assertEquals(2, tree.families.size, "one family per couple: Ana's parents and Milan's parents")
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun parentsGoIntoSlotsBySex() {
        val me = add("Ana")
        val mom = parent(me.id, "Jelena", Sex.F)
        assertEquals(null to mom, index.parents(me.id))
        val dad = parent(me.id, "Milan", Sex.M)
        assertEquals(dad to mom, index.parents(me.id))
    }

    @Test
    fun thirdParentIsRefused() {
        val me = add("Ana")
        parent(me.id, "A", Sex.M)
        parent(me.id, "B", Sex.F)
        assertFalse(editor.canAddParent(me.id))
        assertFailsWith<IllegalStateException> { editor.addParent(me.id, editor.person("C")) }
    }

    @Test
    fun childOfSinglePersonGetsANewFamilyThenSpouseJoinsIt() {
        val mom = add("Jelena", Sex.F)
        val kid = editor.person("Ana").also { apply(editor.addChild(mom.id, it)) }
        assertEquals(null to mom, index.parents(kid.id))

        val dad = editor.person("Milan", sex = Sex.M).also { apply(editor.addSpouse(mom.id, it)) }
        assertEquals(dad to mom, index.parents(kid.id), "the spouse becomes the other parent")
        assertEquals(FamilyType.MARRIED, tree.families.single().type)
    }

    @Test
    fun secondSpouseGetsANewFamily() {
        val dad = add("Milan", Sex.M)
        apply(editor.addSpouse(dad.id, editor.person("Jelena", sex = Sex.F)))
        apply(editor.addSpouse(dad.id, editor.person("Vesna", sex = Sex.F)))
        assertEquals(2, index.familiesAsPartner(dad.id).size)

        assertFailsWith<IllegalArgumentException> { editor.addChild(dad.id, editor.person("Kid")) }
        val second = index.familiesAsPartner(dad.id)[1]
        val kid = editor.person("Kid").also { apply(editor.addChild(dad.id, it, second.id)) }
        assertEquals("Vesna", index.spouse(index.birthFamily(kid.id)!!, dad.id)?.givenNames)
    }

    @Test
    fun wifeAddingHusbandPutsHimFirst() {
        val wife = add("Jelena", Sex.F)
        val husband = editor.person("Milan", sex = Sex.M).also { apply(editor.addSpouse(wife.id, it)) }
        val f = tree.families.single()
        assertEquals(husband.id, f.partner1Id)
        assertEquals(wife.id, f.partner2Id)
    }

    @Test
    fun notesWithDatesReadAsAChronicle() {
        val me = add("Milan", Sex.M)
        apply(
            listOf(
                editor.note(me.id, "Voleo je da peva."),
                editor.note(me.id, "Preselio se u Beograd.", GenDate(year = 1941, month = 5, day = 12)),
                editor.note(me.id, "Napravio kuću.", GenDate(DateQualifier.ABOUT, year = 1937)),
                editor.note(me.id, "Pričao o ratu."),
            ),
        )
        // Dated notes in date order, then the others as they were added.
        assertEquals(
            listOf("Napravio kuću.", "Preselio se u Beograd.", "Voleo je da peva.", "Pričao o ratu."),
            index.notes(me.id).map { it.text },
        )
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun deletePersonCleansUp() {
        val me = add("Ana", Sex.F)
        val dad = parent(me.id, "Milan", Sex.M)
        val mom = parent(me.id, "Jelena", Sex.F)
        val birth = editor.event(dad.id, EventType.BIRTH).also { apply(listOf(it)) }
        val note = editor.note(dad.id, "x").also { apply(listOf(it)) }
        val photo = editor.media("a.jpg", "image/jpeg", "a".repeat(64), 1, 1, listOf(dad.id, mom.id)).also { apply(listOf(it)) }

        apply(editor.deletePerson(dad.id))

        assertTrue(tree.persons.first { it.id == dad.id }.deleted)
        assertTrue(tree.events.first { it.id == birth.id }.deleted)
        assertTrue(tree.notes.first { it.id == note.id }.deleted)
        assertEquals(listOf(mom.id), tree.media.first { it.id == photo.id }.personIds)
        assertEquals(null to mom, index.parents(me.id), "family stays: it has a child")
        assertEquals(emptyList(), validate(tree))

        // Deleting the only child leaves a family with one partner and no children: it goes too.
        apply(editor.deletePerson(me.id))
        assertTrue(tree.families.single().deleted)
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun editsAreStamped() {
        val p = add("Ana")
        val later = TreeEditor(tree, "other", now = { "2027-01-01T00:00:00.000Z" })
        val changed = later.touch(p.copy(givenNames = "Anja"))
        assertEquals("2027-01-01T00:00:00.000Z", changed.updatedAt)
        assertEquals(T0, changed.createdAt)
        assertEquals("other", changed.contributor)
    }

    @Test
    fun withRecordsReplacesInPlaceAndAppends() {
        val a = add("A")
        val b = add("B")
        apply(listOf(a.copy(givenNames = "A2"), editor.person("C")))
        assertEquals(listOf("A2", "B", "C"), tree.persons.map { it.givenNames })
        assertEquals(b, tree.persons[1])
    }

    @Test
    fun namesAreTrimmedAndBlankIsNull() {
        val p = editor.person("  Ana ", " ", birthSurname = "")
        assertEquals("Ana", p.givenNames)
        assertNull(p.surname)
        assertNull(p.birthSurname)
    }
}

class TreeIndexTest {
    @Test
    fun eventsAreInDateOrderAndBirthPrefersMainFact() {
        val tree = sampleTree().let { t ->
            t.copy(
                events = t.events + listOf(
                    event("alt", "milan", EventType.BIRTH, GenDate(year = 1889)).copy(isAlternative = true),
                    event("death", "milan", EventType.DEATH, GenDate(year = 1950)),
                    event("undated", "milan", EventType.RESIDENCE),
                ),
            )
        }
        val index = TreeIndex(tree)
        assertEquals(listOf("alt", "birth", "death", "job", "undated"), index.events("milan").map { it.id })
        assertEquals("birth", index.birth("milan")?.id)
        assertEquals("death", index.death("milan")?.id)
    }

    @Test
    fun deletedRecordsAreInvisible() {
        val tree = sampleTree().let { t -> t.copy(familyChildren = t.familyChildren.map { it.copy(deleted = true) }) }
        val index = TreeIndex(tree)
        assertEquals(null to null, index.parents("petar"))
        assertEquals(emptyList(), index.childrenOf("milan"))
    }

    @Test
    fun fullName() {
        assertEquals("Milan Petrović", person("x", "Milan", "Petrović").fullName)
        assertEquals("Milan", person("x", "Milan", " ").fullName)
        assertNull(person("x").fullName)
    }
}
