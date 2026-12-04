package app.familytreeatlas.core.merge

import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.Tree
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.validate
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.core.text.phoneticKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NOW = "2026-11-28T10:00:00.000Z"
private const val LATER = "2026-11-29T10:00:00.000Z"

/** A small tree builder: person(name, birth year) and family links. */
private class Builder(name: String, val who: String) {
    var tree = TreeFile(tree = Tree("tree-$name", name))
    val editor get() = TreeEditor(tree, who, now = { NOW })
    fun save(r: List<Record>) { tree = tree.withRecords(r) }

    fun person(given: String, surname: String, sex: Sex, born: Int?, place: String? = null): Person {
        val p = editor.person(given, surname, sex)
        save(listOf(p))
        if (born != null) {
            val placeId = place?.let { n -> tree.places.firstOrNull { it.name == n }?.id ?: editor.place(n).also { save(listOf(it)) }.id }
            save(listOf(editor.event(p.id, EventType.BIRTH, GenDate(year = born), placeId)))
        }
        return p
    }

    fun couple(a: Person, b: Person) = save(editor.addSpouse(a.id, b).drop(1))
    fun child(parent: Person, c: Person) = save(editor.addChild(parent.id, c).drop(1))
}

class MergeSessionTest {
    @Test
    fun independentTreesAreSuggestedNotMerged() {
        val a = Builder("A", "a")
        val milan = a.person("Milan", "Petrović", Sex.M, 1880, "Kragujevac")
        val b = Builder("B", "b")
        val milanB = b.person("Милан", "Петровић", Sex.M, 1881, "Крагујевац")
        val session = MergeSession(a.tree, b.tree, "a")
        assertTrue(session.matches.isEmpty(), "nothing merged on its own")
        val s = session.suggestions().single()
        assertEquals(milanB.id to milan.id, s.theirId to s.myId)
        assertTrue(s.score >= 70, "score ${s.score}")
    }

    @Test
    fun differentPeopleAreNotSuggested() {
        val a = Builder("A", "a")
        a.person("Milan", "Petrović", Sex.M, 1880)
        val b = Builder("B", "b")
        b.person("Milan", "Petrović", Sex.M, 1930) // grandson with the same name
        b.person("Milana", "Petrović", Sex.F, 1880) // other sex
        b.person("Dragan", "Petrović", Sex.M, 1880) // brother
        assertEquals(emptyList(), MergeSession(a.tree, b.tree, "a").suggestions())
    }

    @Test
    fun anchorLeadsToRelatives() {
        val a = Builder("A", "a")
        val dad = a.person("Milan", "Petrović", Sex.M, 1880)
        val mom = a.person("Jelena", "Jovanović", Sex.F, null) // maiden name, no date
        a.couple(dad, mom)
        val b = Builder("B", "b")
        val dadB = b.person("Milan", "Petrović", Sex.M, null)
        val momB = b.person("Jelena", "Petrović", Sex.F, 1885) // married name
        b.couple(dadB, momB)
        val session = MergeSession(a.tree, b.tree, "a")
        session.accept(dadB.id, dad.id)
        val next = session.suggestions().first()
        assertEquals(momB.id to mom.id, next.theirId to next.myId)
        assertEquals(1, next.relatives)
    }

    @Test
    fun rejectionsAreRemembered() {
        val a = Builder("A", "a")
        val m = a.person("Milan", "Petrović", Sex.M, 1880)
        val b = Builder("B", "b")
        val t = b.person("Milan", "Petrović", Sex.M, 1882)
        val s1 = MergeSession(a.tree, b.tree, "a")
        s1.reject(t.id, m.id)
        assertEquals(emptyList(), s1.suggestions())
        val result = s1.apply()
        val next = a.tree.withRecords(result.records).copy(mergeMemory = result.memory)
        assertEquals(emptyList(), MergeSession(next, b.tree, "a").suggestions().filter { it.theirId == t.id && it.myId == m.id })
    }

    @Test
    fun differencesHaveSafeDefaults() {
        val a = Builder("A", "a")
        val m = a.person("Milan", "Petrović", Sex.M, 1880)
        val b = Builder("B", "b")
        val t = b.person("Milan", "Petrović", Sex.M, 1881)
        b.save(listOf(b.tree.persons.single().copy(nickname = "Mile")))
        b.save(listOf(b.editor.event(t.id, EventType.DEATH, GenDate(year = 1950))))
        val s = MergeSession(a.tree, b.tree, "a")
        s.accept(t.id, m.id)
        val d = s.differences(t.id).associateBy { it.key }
        assertEquals(Choice.THEIRS, d.getValue("NICKNAME").default, "only they have it: take it")
        assertEquals(Choice.MINE, d.getValue("EVENT:BIRTH").default, "both have it, it differs: keep mine")
        assertEquals(Choice.THEIRS, d.getValue("EVENT:DEATH").default)
        assertTrue(d.getValue("EVENT:BIRTH").canKeepBoth)
    }

    @Test
    fun morePreciseDateOfTheSameYearIsOffered() {
        val a = Builder("A", "a")
        val m = a.person("Petar", "Petrović", Sex.M, 1883)
        a.save(listOf(a.editor.event(m.id, EventType.DEATH, GenDate(year = 1944))))
        val b = Builder("B", "b")
        val t = b.person("Petar", "Petrović", Sex.M, 1883)
        b.save(listOf(b.editor.event(t.id, EventType.DEATH, GenDate(year = 1944, month = 10, day = 17))))
        val s = MergeSession(a.tree, b.tree, "a")
        assertEquals(Choice.THEIRS, s.differences(t.id, m.id).single { it.key == "EVENT:DEATH" }.default)
    }

    @Test
    fun sameDayInTheOtherCalendarIsNoDifference() {
        val a = Builder("A", "a")
        val m = a.person("Petar", "Petrović", Sex.M, 1883)
        a.save(listOf(a.editor.event(m.id, EventType.DEATH, GenDate(year = 1912, month = 5, day = 6, calendar = DateCalendar.JULIAN))))
        val b = Builder("B", "b")
        val t = b.person("Petar", "Petrović", Sex.M, 1883)
        b.save(listOf(b.editor.event(t.id, EventType.DEATH, GenDate(year = 1912, month = 5, day = 19))))
        val s = MergeSession(a.tree, b.tree, "a")
        assertNull(s.differences(t.id, m.id).firstOrNull { it.key == "EVENT:DEATH" })
    }

    @Test
    fun bothKeepsAnAlternativeEvent() {
        val a = Builder("A", "a")
        val m = a.person("Milan", "Petrović", Sex.M, 1890)
        val b = Builder("B", "b")
        val t = b.person("Milan", "Petrović", Sex.M, 1891)
        val s = MergeSession(a.tree, b.tree, "a")
        s.accept(t.id, m.id)
        s.choose(t.id, "EVENT:BIRTH", Choice.BOTH)
        val merged = a.tree.withRecords(s.apply().records)
        val births = TreeIndex(merged).events(m.id).filter { it.type == EventType.BIRTH }
        assertEquals(listOf(1890 to false, 1891 to true), births.map { it.date?.year to it.isAlternative })
        assertEquals("b", births.last().contributor, "the alternative says whose it is")
        assertEquals(m.id, merged.persons.single().id)
        assertTrue(t.id in merged.persons.single().mergedFrom)
    }

    @Test
    fun sameIdsMatchAtOnceAndDeletionsHereStand() {
        val a = Builder("A", "a")
        val m = a.person("Milan", "Petrović", Sex.M, 1880)
        val gone = a.person("Stari", "Zapis", Sex.M, 1800)
        a.save(a.editor.deletePerson(gone.id))
        // B got A's tree earlier: same IDs. B still has the person A deleted.
        val b = TreeFile(tree = a.tree.tree, persons = listOf(m, gone), events = a.tree.events.map { it.copy(deleted = false) })
        val s = MergeSession(a.tree, b, "a")
        assertEquals(mapOf(m.id to m.id), s.matches)
        assertEquals(MatchReason.SAME_ID, s.reason(m.id))
        val result = s.apply()
        assertEquals(0, result.report.personsAdded)
        assertTrue(result.report.keptDeleted >= 1)
        assertTrue(a.tree.withRecords(result.records).persons.first { it.id == gone.id }.deleted, "not brought back")
    }

    @Test
    fun kumoviComeAlongOnce() {
        val a = Builder("A", "a")
        val m = a.person("Milan", "Petrović", Sex.M, 1880)
        val b = Builder("B", "b")
        val t = b.person("Milan", "Petrović", Sex.M, 1880)
        val kum = b.person("Stevan", "Marković", Sex.M, 1850)
        b.save(b.editor.linkAssociation(t.id, kum.id, AssociationRole.GODPARENT))

        val s = MergeSession(a.tree, b.tree, "a")
        s.accept(t.id, m.id)
        val result = s.apply()
        assertEquals(1, result.report.associationsAdded)
        val merged = a.tree.withRecords(result.records).copy(mergeMemory = result.memory)
        val index = TreeIndex(merged)
        assertEquals(listOf("Stevan"), index.associations(m.id).map { index.person(it.associateId)?.givenNames })
        assertEquals(emptyList(), validate(merged))

        // The same file again brings no second kumstvo.
        assertEquals(0, MergeSession(merged, b.tree, "a").apply().report.associationsAdded)
    }

    @Test
    fun noteOnAnotherDateIsAnotherNote() {
        val a = Builder("A", "a")
        val m = a.person("Milan", "Petrović", Sex.M, 1880)
        a.save(listOf(a.editor.note(m.id, "Preselio se.", GenDate(year = 1937)), a.editor.note(m.id, "Voleo je da peva.")))
        val b = Builder("B", "b")
        val t = b.person("Milan", "Petrović", Sex.M, 1880)
        b.save(
            listOf(
                b.editor.note(t.id, "Preselio se.", GenDate(year = 1937, text = "1937")),
                b.editor.note(t.id, "Preselio  se.", GenDate(year = 1950)),
                b.editor.note(t.id, "Voleo je da peva."),
            ),
        )
        val s = MergeSession(a.tree, b.tree, "a")
        s.accept(t.id, m.id)
        val result = s.apply()
        assertEquals(1, result.report.notesAdded)
        val merged = a.tree.withRecords(result.records)
        assertEquals(listOf(1937, 1950, null), TreeIndex(merged).notes(m.id).map { it.date?.year })
    }

    @Test
    fun undoRestoresTheTree() {
        val a = Builder("A", "a")
        val m = a.person("Milan", "Petrović", Sex.M, 1880)
        val b = Builder("B", "b")
        val t = b.person("Milan", "Petrović", Sex.M, 1880)
        b.save(listOf(b.tree.persons.single().copy(nickname = "Mile")))
        b.child(t, b.person("Petar", "Petrović", Sex.M, 1910))
        val before = a.tree
        val s = MergeSession(a.tree, b.tree, "a")
        s.accept(t.id, m.id)
        val merged = a.tree.withRecords(s.apply().records)
        assertEquals(2, merged.persons.size)
        val undo = undoRecords(merged, before, TreeEditor(merged, "a", now = { LATER }))
        val restored = merged.withRecords(undo)
        assertEquals(1, restored.persons.count { !it.deleted })
        assertEquals(null, restored.persons.first { it.id == m.id }.nickname)
        assertEquals(emptyList(), validate(restored))
    }

    @Test
    fun phoneticKeys() {
        assertEquals(phoneticKey("Petrović"), phoneticKey("Petrovich"))
        assertEquals(phoneticKey("Jovanović"), phoneticKey("Jovanovitch"))
        assertEquals(phoneticKey("Đurđević"), phoneticKey("Djurdjevic"))
        assertEquals(phoneticKey("Miloš"), phoneticKey("Milosz"))
        assertTrue(phoneticKey("Petrović") != phoneticKey("Pavlović"))
    }
}

class ConsistencyTest {
    @Test
    fun findsImpossibleFamilies() {
        val t = Builder("T", "t")
        val dad = t.person("Otac", "X", Sex.M, 1900)
        val kid = t.person("Dete", "X", Sex.M, 1905) // father aged 5
        t.child(dad, kid)
        val other = t.person("Drugi", "X", Sex.M, 1880)
        t.save(t.editor.addParent(kid.id, t.editor.person("Majka", "X", Sex.F)))
        // A second birth family with another father.
        val f2 = t.editor.addChild(other.id, kid)
        t.save(f2.drop(1))
        val types = Consistency.check(t.tree).map { it.type }.toSet()
        assertTrue(WarningType.PARENT_TOO_YOUNG in types, types.toString())
        assertTrue(WarningType.TWO_FATHERS in types, types.toString())
    }

    @Test
    fun findsOwnAncestorAndDeathBeforeBirth() {
        val t = Builder("T", "t")
        val a = t.person("A", "X", Sex.M, 1900)
        val b = t.person("B", "X", Sex.M, 1930)
        t.child(a, b)
        t.save(t.editor.addParent(a.id, b).drop(1)) // b is also a's parent: a cycle
        t.save(listOf(t.editor.event(a.id, EventType.DEATH, GenDate(year = 1850, calendar = DateCalendar.GREGORIAN))))
        val types = Consistency.check(t.tree).map { it.type }.toSet()
        assertTrue(WarningType.OWN_ANCESTOR in types)
        assertTrue(WarningType.DEATH_BEFORE_BIRTH in types)
    }

    @Test
    fun cleanTreeHasNoWarnings() {
        val t = Builder("T", "t")
        val dad = t.person("Otac", "X", Sex.M, 1900)
        t.child(dad, t.person("Dete", "X", Sex.M, 1930))
        assertEquals(emptyList(), Consistency.check(t.tree))
        assertNull(Consistency.check(t.tree).firstOrNull())
        assertNotNull(t.tree)
    }
}
