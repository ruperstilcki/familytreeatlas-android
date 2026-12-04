package app.familytreeatlas

import app.familytreeatlas.core.geo.LatLng
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Tree
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.isLiving
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.ui.person.livingStatus
import app.familytreeatlas.ui.person.resolvePlace
import app.familytreeatlas.ui.person.setDeathDate
import app.familytreeatlas.ui.person.upsertGrave
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The person form's death, grave and "deceased" edits (SPEC §5.2). */
class PersonFormEditsTest {
    private val t0 = "2026-11-28T10:15:00.000Z"
    private val year = 2026
    private val gravePoint = LatLng(44.8125, 20.4612)

    private fun person(id: String, living: Boolean? = null) = Person(id = id, createdAt = t0, updatedAt = t0, givenNames = id, living = living)
    private fun event(id: String, owner: String, type: EventType, year: Int? = null, placeId: String? = null) =
        Event(id = id, createdAt = t0, updatedAt = t0, ownerId = owner, type = type, date = year?.let { GenDate(year = it) }, placeId = placeId)
    private fun place(id: String, name: String, point: LatLng? = null) =
        Place(id = id, createdAt = t0, updatedAt = t0, name = name, lat = point?.lat, lng = point?.lng)

    private fun tree(persons: List<Person>, events: List<Event> = emptyList(), places: List<Place> = emptyList()) =
        TreeFile(tree = Tree("tree", "Test"), persons = persons, events = events, places = places)

    private fun TreeFile.burial(personId: String) = TreeIndex(this).burial(personId)
    private fun TreeFile.place(id: String?) = places.first { it.id == id }

    @Test
    fun graveMakesABurialWithTheCemeteryAndCoordinates() {
        val f = tree(listOf(person("ana")))
        val out = upsertGrave(null, "ana", "Novo groblje", gravePoint, f, TreeEditor(f, "me"))
        val after = f.withRecords(out)
        val grave = after.place(after.burial("ana")!!.placeId)
        assertEquals("Novo groblje", grave.name)
        assertEquals(gravePoint, LatLng(grave.lat!!, grave.lng!!))
    }

    @Test
    fun twoGravesInOneCemeteryKeepTheirOwnCoordinates() {
        val f = tree(
            listOf(person("ana"), person("ivan")),
            listOf(event("b-ana", "ana", EventType.BURIAL, placeId = "grave-ana")),
            listOf(place("grave-ana", "Novo groblje", gravePoint)),
        )
        val other = LatLng(44.81, 20.47)
        val after = f.withRecords(upsertGrave(null, "ivan", "Novo groblje", other, f, TreeEditor(f, "me")))
        assertEquals(gravePoint, after.place("grave-ana").let { LatLng(it.lat!!, it.lng!!) })
        val ivan = after.place(after.burial("ivan")!!.placeId)
        assertNotEquals("grave-ana", ivan.id)
        assertEquals(other, LatLng(ivan.lat!!, ivan.lng!!))
    }

    @Test
    fun movingAGraveChangesItsOwnPlaceButNotAPlaceOthersUse() {
        val moved = LatLng(44.8126, 20.4613)
        // Only Ana's burial is in this place: it is changed in place.
        val own = tree(
            listOf(person("ana")),
            listOf(event("b-ana", "ana", EventType.BURIAL, placeId = "grave")),
            listOf(place("grave", "Novo groblje", gravePoint)),
        )
        val ownAfter = own.withRecords(upsertGrave(own.burial("ana"), "ana", "Novo groblje", moved, own, TreeEditor(own, "me")))
        assertEquals("grave", ownAfter.burial("ana")!!.placeId)
        assertEquals(moved.lat, ownAfter.place("grave").lat!!, 0.0)

        // Belgrade is also Ivan's birth place: the grave gets its own place.
        val shared = tree(
            listOf(person("ana"), person("ivan")),
            listOf(event("b-ana", "ana", EventType.BURIAL, placeId = "bg"), event("birth-ivan", "ivan", EventType.BIRTH, placeId = "bg")),
            listOf(place("bg", "Beograd")),
        )
        val sharedAfter = shared.withRecords(upsertGrave(shared.burial("ana"), "ana", "Beograd", moved, shared, TreeEditor(shared, "me")))
        assertNull(sharedAfter.place("bg").lat)
        val grave = sharedAfter.place(sharedAfter.burial("ana")!!.placeId)
        assertNotEquals("bg", grave.id)
        assertEquals("Beograd", grave.name)
        assertEquals(moved.lng, grave.lng!!, 0.0)
    }

    @Test
    fun anUnchangedGraveChangesNothing() {
        val f = tree(
            listOf(person("ana")),
            listOf(event("b-ana", "ana", EventType.BURIAL, placeId = "grave")),
            listOf(place("grave", "Novo groblje", gravePoint)),
        )
        assertEquals(emptyList<Record>(), upsertGrave(f.burial("ana"), "ana", " Novo groblje ", gravePoint, f, TreeEditor(f, "me")))
    }

    @Test
    fun removingTheGraveRemovesAnEmptyBurialButKeepsADatedOne() {
        val f = tree(
            listOf(person("ana"), person("ivan")),
            listOf(
                event("b-ana", "ana", EventType.BURIAL, placeId = "grave"),
                event("b-ivan", "ivan", EventType.BURIAL, year = 1950, placeId = "grave"),
            ),
            listOf(place("grave", "Novo groblje")),
        )
        val editor = TreeEditor(f, "me")
        val ana = f.withRecords(upsertGrave(f.burial("ana"), "ana", "", null, f, editor))
        assertNull(ana.burial("ana"))
        val ivan = f.withRecords(upsertGrave(f.burial("ivan"), "ivan", "", null, f, editor))
        assertEquals(GenDate(year = 1950), ivan.burial("ivan")!!.date)
        assertNull(ivan.burial("ivan")!!.placeId)
    }

    @Test
    fun typedPlacesPreferTheCurrentOneThenOnesWithoutCoordinates() {
        val f = tree(
            listOf(person("ana")),
            places = listOf(place("grave", "Beograd", gravePoint), place("city", "Beograd")),
        )
        val editor = TreeEditor(f, "me")
        assertEquals("city", resolvePlace("beograd", f, editor).first)
        assertEquals("grave", resolvePlace("Београд", f, editor, currentId = "grave").first)
    }

    @Test
    fun deathDateKeepsTheDeathPlaceAndTheEvent() {
        val f = tree(listOf(person("ana")), listOf(event("d", "ana", EventType.DEATH, year = 1950, placeId = "bg")), listOf(place("bg", "Beograd")))
        val editor = TreeEditor(f, "me")
        val death = f.events.first()
        val changed = setDeathDate(death, "ana", GenDate(year = 1951), editor).single() as Event
        assertEquals("bg", changed.placeId)
        val cleared = setDeathDate(death, "ana", null, editor).single() as Event
        assertFalse(cleared.deleted)
        assertNull(cleared.date)
        assertEquals(emptyList<Record>(), setDeathDate(death, "ana", GenDate(year = 1950), editor))
        assertEquals(emptyList<Record>(), setDeathDate(null, "ana", null, editor))
    }

    private fun status(p: Person, deceased: Boolean?, f: TreeFile, records: List<Record> = emptyList()): Pair<Boolean?, List<Record>> =
        livingStatus(p, deceased, records, f, TreeEditor(f, "me"), year)

    private fun counts(p: Person, living: Boolean?, f: TreeFile, records: List<Record>) =
        isLiving(p.copy(living = living), f.withRecords(records).events, year)

    @Test
    fun deceasedWithoutADateGetsADeathWithoutADate() {
        val ana = person("ana")
        val f = tree(listOf(ana), listOf(event("birth", "ana", EventType.BIRTH, 1990)))
        val (living, added) = status(ana, true, f)
        assertNull(living)
        val death = added.single() as Event
        assertEquals(EventType.DEATH, death.type)
        assertNull(death.date)
        assertFalse(counts(ana, living, f, added))
    }

    @Test
    fun deceasedByAgeOrByADeathNeedsNothing() {
        val old = person("old")
        val f = tree(listOf(old), listOf(event("birth", "old", EventType.BIRTH, 1850)))
        assertEquals(null to emptyList<Record>(), status(old, true, f))
        // A contradicting "living" by hand gives way to the death the form saves.
        val marked = person("marked", living = true)
        val g = tree(listOf(marked), listOf(event("death", "marked", EventType.DEATH, 1950)))
        assertEquals(null to emptyList<Record>(), status(marked, true, g))
    }

    @Test
    fun livingIsMarkedByHandOnlyWhenTheRuleSaysOtherwise() {
        val young = person("young")
        val f = tree(listOf(young), listOf(event("birth", "young", EventType.BIRTH, 1990)))
        assertEquals(null to emptyList<Record>(), status(young, false, f))
        val old = person("old")
        val g = tree(listOf(old), listOf(event("birth", "old", EventType.BIRTH, 1920)))
        val (living, added) = status(old, false, g)
        assertEquals(true, living)
        assertTrue(added.isEmpty())
    }

    @Test
    fun livingAfterAllKeepsTheDeathAndTheBurial() {
        val ana = person("ana")
        val f = tree(listOf(ana), listOf(event("death", "ana", EventType.DEATH, 2020), event("burial", "ana", EventType.BURIAL)))
        val (living, added) = status(ana, false, f)
        assertEquals(true, living)
        assertTrue(added.isEmpty())
        // Deceased again: the death on record is enough, the hand-made mark goes.
        assertEquals(null to emptyList<Record>(), status(ana.copy(living = true), true, f))
    }

    @Test
    fun noChoiceKeepsTheStoredValue() {
        val p = person("p", living = false)
        val f = tree(listOf(p), listOf(event("birth", "p", EventType.BIRTH, 1990)))
        assertEquals(false to emptyList<Record>(), status(p, null, f))
        assertEquals(false to emptyList<Record>(), status(p, true, f))
    }
}
