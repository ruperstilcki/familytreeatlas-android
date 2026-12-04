package app.familytreeatlas.core.date

import app.familytreeatlas.core.model.DateCalendar.GREGORIAN
import app.familytreeatlas.core.model.DateCalendar.JULIAN
import app.familytreeatlas.core.model.DateQualifier.ABOUT
import app.familytreeatlas.core.model.DateQualifier.AFTER
import app.familytreeatlas.core.model.DateQualifier.BEFORE
import app.familytreeatlas.core.model.DateQualifier.BETWEEN
import app.familytreeatlas.core.model.DateQualifier.CALCULATED
import app.familytreeatlas.core.model.DateQualifier.ESTIMATED
import app.familytreeatlas.core.model.DateQualifier.EXACT
import app.familytreeatlas.core.model.DateQualifier.FROM_TO
import app.familytreeatlas.core.model.GenDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GedcomDatesTest {
    private fun parts(text: String) = GedcomDates.parse(text).copy(text = null)

    @Test
    fun simpleDates() {
        assertEquals(GenDate(year = 1890), parts("1890"))
        assertEquals(GenDate(year = 1890, month = 3), parts("MAR 1890"))
        assertEquals(GenDate(year = 1890, month = 3, day = 15), parts("15 MAR 1890"))
        assertEquals(GenDate(year = 1890, month = 3, day = 15), parts("15 mar 1890")) // case-insensitive
    }

    @Test
    fun qualifiersAndRanges() {
        assertEquals(GenDate(ABOUT, 1890), parts("ABT 1890"))
        assertEquals(GenDate(CALCULATED, 1890), parts("CAL 1890"))
        assertEquals(GenDate(ESTIMATED, 1890), parts("EST 1890"))
        assertEquals(GenDate(BEFORE, 1900, 1, 1), parts("BEF 1 JAN 1900"))
        assertEquals(GenDate(AFTER, 1900), parts("AFT 1900"))
        assertEquals(GenDate(BETWEEN, 1880, endYear = 1885), parts("BET 1880 AND 1885"))
        assertEquals(GenDate(FROM_TO, 1900, endYear = 1910), parts("FROM 1900 TO 1910"))
        assertEquals(GenDate(FROM_TO, 1900), parts("FROM 1900"))
        assertEquals(GenDate(FROM_TO, endYear = 1910), parts("TO 1910"))
    }

    @Test
    fun calendars() {
        assertEquals(GenDate(ABOUT, 1890, calendar = JULIAN), parts("ABT @#DJULIAN@ 1890"))
        assertEquals(GenDate(year = 1890, month = 3, day = 3, calendar = JULIAN), parts("@#DJULIAN@ 3 MAR 1890"))
        assertEquals(GenDate(year = 1890, calendar = JULIAN), parts("JULIAN 1890")) // GEDCOM 7
        assertEquals(GenDate(year = 1890, calendar = GREGORIAN), parts("@#DGREGORIAN@ 1890"))
    }

    @Test
    fun dualYearCountsAsTheLaterYear() {
        assertEquals(GenDate(year = 1750, month = 2, day = 11), parts("11 FEB 1749/50"))
    }

    @Test
    fun unsupportedStaysText() {
        for (text in listOf("(during the war)", "@#DHEBREW@ 5650", "@#DFRENCH R@ 1 VEND 12", "HEBREW 5650", "100 B.C.", "abt. 1890", "", "1890 1891")) {
            val d = GedcomDates.parse(text)
            assertEquals(GenDate(text = text.trim()), d, text)
        }
    }

    @Test
    fun interpretedDateKeepsPhraseInText() {
        val d = GedcomDates.parse("INT 1890 (about the time of the flood)")
        assertEquals(1890, d.year)
        assertEquals("INT 1890 (about the time of the flood)", d.text)
    }

    @Test
    fun formatReusesOriginalText() {
        for (text in listOf("11 FEB 1749/50", "abt 1890", "INT 1890 (flood)", "(during the war)", "@#DHEBREW@ 5650", "JULIAN 1890")) {
            assertEquals(text, GedcomDates.format(GedcomDates.parse(text)), text)
        }
    }

    @Test
    fun formatCanonicalWhenTextDiffers() {
        assertEquals("ABT @#DJULIAN@ 1890", GedcomDates.format(GenDate(ABOUT, 1890, calendar = JULIAN)))
        assertEquals("15 MAR 1890", GedcomDates.format(GenDate(year = 1890, month = 3, day = 15, text = "15.3.1890.")))
        assertEquals("BET @#DJULIAN@ 1880 AND @#DJULIAN@ 1885", GedcomDates.format(GenDate(BETWEEN, 1880, endYear = 1885, calendar = JULIAN)))
        assertEquals("FROM 1900 TO 1910", GedcomDates.format(GenDate(FROM_TO, 1900, endYear = 1910)))
        assertEquals("TO 1910", GedcomDates.format(GenDate(FROM_TO, endYear = 1910)))
        assertNull(GedcomDates.format(GenDate()))
    }

    @Test
    fun canonicalOutputParsesBack() {
        val dates = listOf(
            GenDate(year = 1890), GenDate(ABOUT, 1890, 3, calendar = JULIAN), GenDate(BEFORE, 1900, 1, 1),
            GenDate(BETWEEN, 1880, 5, null, 1885, 6, 7), GenDate(FROM_TO, endYear = 1910, calendar = JULIAN),
        )
        for (d in dates) assertEquals(d, parts(GedcomDates.format(d)!!), d.toString())
    }
}

class DateInputTest {
    private fun parts(text: String, calendar: app.familytreeatlas.core.model.DateCalendar = GREGORIAN) =
        parseDateInput(text, calendar)?.copy(text = null)

    @Test
    fun numericSerbianAndIso() {
        assertEquals(GenDate(year = 1890), parts("1890"))
        assertEquals(GenDate(year = 1890), parts("1890."))
        assertEquals(GenDate(year = 1890, month = 3, day = 15), parts("15.3.1890."))
        assertEquals(GenDate(year = 1890, month = 3, day = 15), parts("15. 3. 1890."))
        assertEquals(GenDate(year = 1890, month = 3), parts("3.1890"))
        assertEquals(GenDate(year = 1890, month = 3, day = 15), parts("1890-03-15"))
        assertEquals(GenDate(year = 1890, month = 3), parts("1890-03"))
    }

    @Test
    fun monthNamesAndRomanNumerals() {
        assertEquals(GenDate(year = 1890, month = 3, day = 15), parts("15. III 1890."))
        assertEquals(GenDate(year = 1890, month = 1, day = 15), parts("15. I 1890."))
        assertEquals(GenDate(year = 1890, month = 3, day = 15), parts("15 March 1890"))
        assertEquals(GenDate(year = 1890, month = 3, day = 15), parts("March 15, 1890"))
        assertEquals(GenDate(year = 1890, month = 8, day = 15), parts("15. avgust 1890."))
        assertEquals(GenDate(year = 1890, month = 8, day = 15), parts("15. август 1890."))
    }

    @Test
    fun qualifiersInBothLanguages() {
        assertEquals(GenDate(ABOUT, 1890), parts("oko 1890"))
        assertEquals(GenDate(ABOUT, 1890), parts("око 1890."))
        assertEquals(GenDate(ABOUT, 1890), parts("~1890"))
        assertEquals(GenDate(ABOUT, 1890), parts("1890?"))
        assertEquals(GenDate(ABOUT, 1890), parts("abt 1890"))
        assertEquals(GenDate(ABOUT, 1890), parts("cca. 1890"))
        assertEquals(GenDate(BEFORE, 1900), parts("pre 1900"))
        assertEquals(GenDate(AFTER, 1900), parts("posle 1900"))
        assertEquals(GenDate(AFTER, 1900), parts("после 1900"))
        assertEquals(GenDate(ESTIMATED, 1900), parts("procena 1900"))
    }

    @Test
    fun datesAsTheAppShowsThemAreReadBack() {
        assertEquals(GenDate(ESTIMATED, 1900), parts("proc. 1900."))
        assertEquals(GenDate(ESTIMATED, 1900), parts("проц. 1900."))
        assertEquals(GenDate(CALCULATED, 1900), parts("izrač. 1900."))
        assertEquals(GenDate(CALCULATED, 1900), parts("израч. 1900."))
        assertEquals(GenDate(ESTIMATED, 1900), parts("est. 1900"))
        assertEquals(GenDate(CALCULATED, 1900), parts("calc. 1900"))
        assertEquals(GenDate(FROM_TO, endYear = 1910), parts("until 1910"))
        assertEquals(GenDate(FROM_TO, 1900, 5, 1, 1910, 6, 2), parts("from 1 May 1900 until 2 Jun 1910"))
        assertEquals(GenDate(FROM_TO, 1900, 5, 1, 1910, 6, 2), parts("od 1. 5. 1900. do 2. 6. 1910."))
    }

    @Test
    fun ranges() {
        assertEquals(GenDate(BETWEEN, 1880, endYear = 1885), parts("između 1880 i 1885"))
        assertEquals(GenDate(BETWEEN, 1880, endYear = 1885), parts("између 1880. и 1885."))
        assertEquals(GenDate(BETWEEN, 1880, endYear = 1885), parts("1880-1885"))
        assertEquals(GenDate(BETWEEN, 1880, 1, 15, 1880, 2, 20), parts("između 15. i 1880. i 20. ii 1880."))
        assertEquals(GenDate(FROM_TO, 1900, endYear = 1910), parts("od 1900 do 1910"))
        assertEquals(GenDate(FROM_TO, 1900), parts("od 1900."))
        assertEquals(GenDate(FROM_TO, endYear = 1910), parts("do 1910"))
    }

    @Test
    fun calendarComesFromTheUiUnlessGedcomNamesOne() {
        assertEquals(JULIAN, parseDateInput("oko 1890", JULIAN)?.calendar)
        assertEquals(JULIAN, parseDateInput("ABT @#DJULIAN@ 1890", GREGORIAN)?.calendar)
        assertEquals(JULIAN, parseDateInput("11 FEB 1749/50", JULIAN)?.calendar)
    }

    @Test
    fun keepsOriginalText() {
        assertEquals("15. III 1890.", parseDateInput("  15. III 1890. ")?.text)
    }

    @Test
    fun unknownTextAndBlank() {
        assertNull(parseDateInput("   "))
        assertEquals(GenDate(text = "za vreme rata"), parseDateInput("za vreme rata"))
        assertNull(parseDateInput("15.13.1890")?.year) // month 13: not understood
    }

    @Test
    fun invalidButUnderstoodDatesAreFlagged() {
        val d = parseDateInput("30.2.1890")!!
        assertEquals(1890, d.year)
        assertEquals(1, d.problems().size)
    }
}
