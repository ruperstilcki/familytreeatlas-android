package app.familytreeatlas.core.model

import app.familytreeatlas.core.model.DateCalendar.GREGORIAN
import app.familytreeatlas.core.model.DateCalendar.JULIAN
import app.familytreeatlas.core.model.DateQualifier.ABOUT
import app.familytreeatlas.core.model.DateQualifier.AFTER
import app.familytreeatlas.core.model.DateQualifier.BEFORE
import app.familytreeatlas.core.model.DateQualifier.BETWEEN
import app.familytreeatlas.core.model.DateQualifier.FROM_TO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GenDateTest {
    private fun valid(d: GenDate) = assertEquals(emptyList(), d.problems(), d.toString())
    private fun invalid(d: GenDate) = assertTrue(d.problems().isNotEmpty(), "expected a problem: $d")

    @Test
    fun partialDatesAreValid() {
        valid(GenDate())
        valid(GenDate(year = 1890))
        valid(GenDate(year = 1890, month = 3))
        valid(GenDate(ABOUT, year = 1890, calendar = JULIAN, text = "ABT @#DJULIAN@ 1890"))
        valid(GenDate(text = "during the war")) // not understood: only the text is kept
    }

    @Test
    fun missingHigherPartIsInvalid() {
        invalid(GenDate(month = 3))
        invalid(GenDate(year = 1890, day = 5))
    }

    @Test
    fun outOfRangeMonthAndDayAreInvalid() {
        invalid(GenDate(year = 1890, month = 13))
        invalid(GenDate(year = 1890, month = 0))
        invalid(GenDate(year = 1890, month = 4, day = 31))
        invalid(GenDate(year = 1890, month = 1, day = 0))
    }

    @Test
    fun leapDaysFollowTheCalendar() {
        // 1900 is a leap year in the Julian calendar only.
        valid(GenDate(year = 1900, month = 2, day = 29, calendar = JULIAN))
        invalid(GenDate(year = 1900, month = 2, day = 29, calendar = GREGORIAN))
        valid(GenDate(year = 2000, month = 2, day = 29, calendar = GREGORIAN))
        invalid(GenDate(year = 1901, month = 2, day = 29, calendar = JULIAN))
    }

    @Test
    fun rangesNeedTheirEnds() {
        valid(GenDate(BETWEEN, year = 1880, endYear = 1885))
        invalid(GenDate(BETWEEN, year = 1880))
        valid(GenDate(FROM_TO, year = 1900))
        valid(GenDate(FROM_TO, endYear = 1910))
        invalid(GenDate(FROM_TO))
        invalid(GenDate(ABOUT, year = 1880, endYear = 1885))
    }

    @Test
    fun rangeEndBeforeStartIsInvalid() {
        invalid(GenDate(BETWEEN, year = 1885, endYear = 1880))
        invalid(GenDate(BETWEEN, year = 1880, month = 5, endYear = 1880, endMonth = 4))
        valid(GenDate(BETWEEN, year = 1880, month = 5, endYear = 1880)) // unknown end month: can't tell
    }

    @Test
    fun latestYearIsTheUpperBound() {
        assertEquals(1890, GenDate(ABOUT, year = 1890).latestYear)
        assertEquals(1890, GenDate(BEFORE, year = 1890).latestYear)
        assertNull(GenDate(AFTER, year = 1890).latestYear)
        assertEquals(1885, GenDate(BETWEEN, year = 1880, endYear = 1885).latestYear)
        assertNull(GenDate(FROM_TO, year = 1900).latestYear)
        assertNull(GenDate(text = "unknown").latestYear)
    }

    @Test
    fun leapYearRules() {
        assertTrue(isLeapYear(1900, JULIAN))
        assertFalse(isLeapYear(1900, GREGORIAN))
        assertTrue(isLeapYear(2000, GREGORIAN))
        assertEquals(29, daysInMonth(1600, 2, GREGORIAN))
        assertEquals(30, daysInMonth(1890, 11, JULIAN))
    }
}
