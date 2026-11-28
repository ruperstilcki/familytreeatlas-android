package app.familytreeatlas.core.text

import app.familytreeatlas.core.model.Person
import kotlin.test.Test
import kotlin.test.assertEquals

class NormalizeTest {
    @Test
    fun specExampleIsOneName() {
        // SPEC §9.2: Ђурић = Đurić = Djuric = Duric
        val forms = listOf("Ђурић", "Đurić", "Djuric", "Duric", "ĐURIĆ", "đurić")
        assertEquals(setOf("duric"), forms.map(::normalizeName).toSet())
    }

    @Test
    fun cyrillicMatchesLatin() {
        assertEquals(normalizeName("Ljubica Njegoš"), normalizeName("Љубица Његош"))
        assertEquals(normalizeName("Džaković"), normalizeName("Џаковић"))
        assertEquals("petrovic", normalizeName("Петровић"))
        assertEquals("zivkovic", normalizeName("Živković"))
    }

    @Test
    fun foreignDiacriticsAreRemoved() {
        assertEquals("muller", normalizeName("Müller"))
        assertEquals("francois", normalizeName("François"))
        assertEquals("strasse", normalizeName("Straße"))
        assertEquals("lodz", normalizeName("Łódź"))
    }

    @Test
    fun decomposedMarksAreRemoved() {
        assertEquals("cacak", normalizeName("Čačak")) // C + combining caron
    }

    @Test
    fun punctuationAndSpacesCollapse() {
        assertEquals("ana marija petrovic", normalizeName("  Ana-Marija,  Petrović. "))
        assertEquals("", normalizeName(" - "))
    }

    @Test
    fun foldTextKeepsDj() {
        assertEquals("djordje", foldText("Ђорђе"))
        assertEquals("djordje", foldText("Đorđe"))
    }
}

class PersonSearchTest {
    private fun p(id: String, given: String?, surname: String?, birthSurname: String? = null, nickname: String? = null) =
        Person(id, "t", "t", givenNames = given, surname = surname, birthSurname = birthSurname, nickname = nickname)

    private val people = listOf(
        p("1", "Milan", "Petrović"),
        p("2", "Милица", "Петровић", birthSurname = "Јовановић"),
        p("3", "Petar", "Đurić", nickname = "Pera"),
        p("4", "Mila", "Marković"),
        p("5", "Milan", "Petrović").copy(deleted = true),
    )

    private fun ids(query: String) = searchPersons(people, query).map { it.id }

    @Test
    fun findsAcrossScripts() {
        assertEquals(listOf("1", "2"), ids("petrovic"))
        assertEquals(listOf("1", "2"), ids("Петровић"))
        assertEquals(listOf("3"), ids("djuric"))
        assertEquals(listOf("3"), ids("Ђурић"))
    }

    @Test
    fun everyWordMustMatchAPrefix() {
        assertEquals(listOf("1", "2"), ids("mil petr"))
        assertEquals(listOf("2"), ids("milica"))
        assertEquals(emptyList(), ids("milan markovic"))
    }

    @Test
    fun exactWordsRankFirst() {
        // "mila" is a whole word for Mila and only a prefix of Milan and Milica.
        assertEquals("4", ids("mila").first())
    }

    @Test
    fun searchesBirthSurnameAndNickname() {
        assertEquals(listOf("2"), ids("jovanovic"))
        assertEquals(listOf("3"), ids("pera"))
    }

    @Test
    fun skipsDeletedAndEmptyQueries() {
        assertEquals(emptyList(), searchPersons(people, "  "))
        assertEquals(false, "5" in ids("milan"))
    }
}
