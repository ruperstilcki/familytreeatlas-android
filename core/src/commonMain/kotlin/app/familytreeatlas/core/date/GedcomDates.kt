package app.familytreeatlas.core.date

import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.DateQualifier
import app.familytreeatlas.core.model.GenDate

/**
 * GEDCOM `DATE` values (5.5.1 and 7.0) to and from [GenDate].
 *
 * Calendars other than Gregorian and Julian, B.C. dates and phrases are kept as text only;
 * nothing is lost, they just have no parsed parts.
 */
object GedcomDates {
    private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

    /** Parses a GEDCOM date. The original text is always kept in [GenDate.text]. */
    fun parse(text: String): GenDate {
        val original = text.trim()
        return parseOrNull(original) ?: GenDate(text = original)
    }

    /**
     * Writes a date for GEDCOM 5.5.1. The original text is reused when it means the same as
     * [date], so a file round-trips unchanged; a date with only text is written as it was.
     */
    fun format(date: GenDate): String? {
        val text = date.text?.trim()?.takeIf { it.isNotEmpty() && '\n' !in it && '\r' !in it }
        if (text != null && parseOrNull(text) == date.copy(text = text)) return text
        return canonical(date) ?: text
    }

    private fun canonical(d: GenDate): String? {
        val escape = if (d.calendar == DateCalendar.JULIAN) "@#DJULIAN@ " else ""
        fun value(y: Int?, m: Int?, day: Int?): String? {
            if (y == null || y <= 0) return null
            return buildString {
                append(escape)
                if (m != null && m in 1..12) {
                    if (day != null) append(day).append(' ')
                    append(MONTHS[m - 1]).append(' ')
                }
                append(y)
            }
        }
        val start = value(d.year, d.month, d.day)
        val end = value(d.endYear, d.endMonth, d.endDay)
        return when (d.qualifier) {
            DateQualifier.EXACT -> start
            DateQualifier.ABOUT -> start?.let { "ABT $it" }
            DateQualifier.ESTIMATED -> start?.let { "EST $it" }
            DateQualifier.CALCULATED -> start?.let { "CAL $it" }
            DateQualifier.BEFORE -> start?.let { "BEF $it" }
            DateQualifier.AFTER -> start?.let { "AFT $it" }
            DateQualifier.BETWEEN -> if (start != null && end != null) "BET $start AND $end" else null
            DateQualifier.FROM_TO -> when {
                start != null && end != null -> "FROM $start TO $end"
                start != null -> "FROM $start"
                end != null -> "TO $end"
                else -> null
            }
        }
    }

    private class Value(val calendar: DateCalendar?, val year: Int, val month: Int?, val day: Int?)

    private fun parseOrNull(original: String): GenDate? {
        val upper = original.uppercase()
        if (upper.isEmpty() || upper.startsWith("(")) return null // a phrase
        // GEDCOM 5.5.1 "@#DFRENCH R@" contains a space; join it so tokens split cleanly.
        val tokens = upper.replace("@#DFRENCH R@", "@#DFRENCH_R@").split(' ', '\t').filter { it.isNotEmpty() }.toMutableList()
        if (tokens.firstOrNull() == "INT") {
            // INT <date> (<phrase>): the date is what counts; the phrase stays in the text.
            val phrase = tokens.indexOfFirst { it.startsWith("(") }
            if (phrase > 0) while (tokens.size > phrase) tokens.removeAt(tokens.lastIndex)
            tokens.removeAt(0)
        }

        val qualifier: DateQualifier
        var start: Value? = null
        var end: Value? = null
        when (tokens.firstOrNull()) {
            "ABT", "CAL", "EST", "BEF", "AFT" -> {
                qualifier = when (tokens.removeAt(0)) {
                    "ABT" -> DateQualifier.ABOUT
                    "CAL" -> DateQualifier.CALCULATED
                    "EST" -> DateQualifier.ESTIMATED
                    "BEF" -> DateQualifier.BEFORE
                    else -> DateQualifier.AFTER
                }
                start = value(tokens) ?: return null
            }
            "BET" -> {
                qualifier = DateQualifier.BETWEEN
                tokens.removeAt(0)
                val and = tokens.indexOf("AND").takeIf { it > 0 } ?: return null
                start = value(tokens.subList(0, and).toMutableList()) ?: return null
                end = value(tokens.subList(and + 1, tokens.size).toMutableList()) ?: return null
                tokens.clear()
            }
            "FROM" -> {
                qualifier = DateQualifier.FROM_TO
                tokens.removeAt(0)
                val to = tokens.indexOf("TO")
                if (to >= 0) {
                    start = value(tokens.subList(0, to).toMutableList()) ?: return null
                    end = value(tokens.subList(to + 1, tokens.size).toMutableList()) ?: return null
                    tokens.clear()
                } else {
                    start = value(tokens) ?: return null
                }
            }
            "TO" -> {
                qualifier = DateQualifier.FROM_TO
                tokens.removeAt(0)
                end = value(tokens) ?: return null
            }
            else -> {
                qualifier = DateQualifier.EXACT
                start = value(tokens) ?: return null
            }
        }
        if (tokens.isNotEmpty()) return null

        val calendars = listOfNotNull(start?.calendar, end?.calendar).distinct()
        if (calendars.size > 1) return null
        return GenDate(
            qualifier = qualifier,
            year = start?.year, month = start?.month, day = start?.day,
            endYear = end?.year, endMonth = end?.month, endDay = end?.day,
            calendar = calendars.firstOrNull() ?: DateCalendar.GREGORIAN,
            text = original,
        )
    }

    /** Consumes `[calendar] [[day] month] year` from the front of [tokens]. */
    private fun value(tokens: MutableList<String>): Value? {
        var calendar: DateCalendar? = null
        when (tokens.firstOrNull()) {
            "@#DGREGORIAN@", "GREGORIAN" -> { calendar = DateCalendar.GREGORIAN; tokens.removeAt(0) }
            "@#DJULIAN@", "JULIAN" -> { calendar = DateCalendar.JULIAN; tokens.removeAt(0) }
            null -> return null
            else -> if (tokens[0].startsWith("@#") || tokens[0] in setOf("HEBREW", "FRENCH_R")) return null
        }
        var day: Int? = null
        var month: Int? = null
        if (tokens.size >= 3 && tokens[0].all(Char::isDigit) && tokens[0].length <= 2 && tokens[1] in MONTHS) {
            day = tokens.removeAt(0).toInt()
        }
        if (tokens.size >= 2 && tokens[0] in MONTHS) month = MONTHS.indexOf(tokens.removeAt(0)) + 1
        val yearToken = tokens.firstOrNull() ?: return null
        val year = parseYear(yearToken, dual = calendar != DateCalendar.JULIAN) ?: return null
        tokens.removeAt(0)
        if (tokens.firstOrNull() in setOf("B.C.", "BC", "BCE")) return null
        return Value(calendar, year, month, day)
    }

    /** `1890`, or a dual year `1749/50` (Old/New Style), which counts as the later year. */
    private fun parseYear(token: String, dual: Boolean): Int? {
        val slash = token.indexOf('/')
        if (slash < 0) return token.takeIf { it.isNotEmpty() && it.length <= 4 && it.all(Char::isDigit) }?.toInt()?.takeIf { it > 0 }
        if (!dual) return null
        val first = token.substring(0, slash).toIntOrNull() ?: return null
        val second = token.substring(slash + 1)
        if (second.length != 2 || !second.all(Char::isDigit)) return null
        return first + 1
    }
}
