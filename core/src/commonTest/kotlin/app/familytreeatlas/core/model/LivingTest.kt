package app.familytreeatlas.core.model

import app.familytreeatlas.core.model.EventType.BIRTH
import app.familytreeatlas.core.model.EventType.BURIAL
import app.familytreeatlas.core.model.EventType.DEATH
import app.familytreeatlas.core.model.EventType.RESIDENCE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LivingTest {
    private val year = 2026
    private val p = person("p")

    private fun living(vararg events: Event, person: Person = p) = isLiving(person, events.asList(), year)

    @Test
    fun noDataMeansLiving() = assertTrue(living())

    @Test
    fun bornUnder100YearsAgoIsLiving() {
        assertTrue(living(event("b", "p", BIRTH, GenDate(year = 1950))))
        assertTrue(living(event("b", "p", BIRTH, GenDate(year = 1927))))
        assertFalse(living(event("b", "p", BIRTH, GenDate(year = 1926))))
    }

    @Test
    fun deathOrBurialMeansNotLiving() {
        assertFalse(living(event("b", "p", BIRTH, GenDate(year = 1990)), event("d", "p", DEATH)))
        assertFalse(living(event("s", "p", BURIAL)))
    }

    @Test
    fun otherEventsBoundTheBirthYear() {
        // Birth unknown, but lived somewhere in 1900: born before that.
        assertFalse(living(event("r", "p", RESIDENCE, GenDate(year = 1900))))
        assertTrue(living(event("r", "p", RESIDENCE, GenDate(year = 1980))))
    }

    @Test
    fun uncertainDatesErrTowardsLiving() {
        // "After 1900" has no upper bound, so it proves nothing.
        assertTrue(living(event("b", "p", BIRTH, GenDate(DateQualifier.AFTER, year = 1900))))
        // "Between 1920 and 1930": could be 1930, which is under 100 years.
        assertTrue(living(event("b", "p", BIRTH, GenDate(DateQualifier.BETWEEN, year = 1920, endYear = 1930))))
    }

    @Test
    fun userChoiceWins() {
        assertFalse(living(person = p.copy(living = false)))
        assertTrue(living(event("d", "p", DEATH), person = p.copy(living = true)))
    }

    @Test
    fun ignoresOtherOwnersAndDeletedEvents() {
        assertTrue(living(event("d", "someone-else", DEATH)))
        assertTrue(living(event("d", "p", DEATH).copy(deleted = true)))
    }

    @Test
    fun markedLivingKeepsDeathAndBurialButDoesNotShowThem() {
        val events = listOf(
            event("b", "p", BIRTH, GenDate(year = 1960)),
            event("d", "p", DEATH, GenDate(year = 2020)),
            event("s", "p", BURIAL),
        )
        val marked = TreeIndex(TreeFile(tree = Tree("t", "T"), persons = listOf(person("p", living = true)), events = events))
        assertNull(marked.death("p"))
        assertNull(marked.burial("p"))
        assertEquals(listOf("b"), marked.shownEvents("p").map { it.id })
        assertEquals(3, marked.events("p").size)

        val unmarked = TreeIndex(TreeFile(tree = Tree("t", "T"), persons = listOf(person("p")), events = events))
        assertEquals("d", unmarked.death("p")?.id)
        assertEquals("s", unmarked.burial("p")?.id)
        assertEquals(3, unmarked.shownEvents("p").size)
    }
}
