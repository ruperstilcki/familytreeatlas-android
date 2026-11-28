package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class DateQualifier {
    /** Exact date (as exact as the known parts). */
    EXACT,

    /** GEDCOM `ABT`. */
    ABOUT,

    /** GEDCOM `EST`. */
    ESTIMATED,

    /** GEDCOM `CAL`. */
    CALCULATED,

    /** GEDCOM `BEF`. */
    BEFORE,

    /** GEDCOM `AFT`. */
    AFTER,

    /** GEDCOM `BET … AND …`: sometime in the range. Needs both ends. */
    BETWEEN,

    /** GEDCOM `FROM … TO …`: a period. Either end may be missing (`FROM 1900`, `TO 1910`). */
    FROM_TO,
}

@Serializable
enum class DateCalendar {
    GREGORIAN,

    /** Church books in Serbia used the Julian calendar until 1919 (SPEC §5.2). */
    JULIAN,
}

/**
 * A genealogical date (SPEC §5.2): any of year, month and day may be unknown.
 *
 * The first date is in [year]/[month]/[day]. [BETWEEN][DateQualifier.BETWEEN] and
 * [FROM_TO][DateQualifier.FROM_TO] also use [endYear]/[endMonth]/[endDay]. A date whose text
 * could not be understood has no parts at all and keeps only [text].
 */
@Serializable
data class GenDate(
    val qualifier: DateQualifier = DateQualifier.EXACT,
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
    val endYear: Int? = null,
    val endMonth: Int? = null,
    val endDay: Int? = null,
    val calendar: DateCalendar = DateCalendar.GREGORIAN,
    /** The original text, as typed or imported (e.g. `ABT @#DJULIAN@ 1890`). Always kept. */
    val text: String? = null,
) {
    val hasEnd: Boolean get() = endYear != null || endMonth != null || endDay != null

    /**
     * For sorting events: `yyyymmdd` of the start (or the end when there is no start), with
     * unknown month and day as 0. `null` when there is no year.
     */
    val sortKey: Int?
        get() {
            val (y, m, d) = if (year != null) Triple(year, month, day) else Triple(endYear ?: return null, endMonth, endDay)
            return y * 10_000 + (m ?: 0) * 100 + (d ?: 0)
        }

    /**
     * The latest year the date can fall in, or `null` if it has no upper bound (`AFT 1900`) or
     * no year. Used where erring towards "more recent" is the safe choice, as in [isLiving].
     */
    val latestYear: Int?
        get() = when (qualifier) {
            DateQualifier.AFTER -> null
            DateQualifier.BETWEEN, DateQualifier.FROM_TO -> if (hasEnd) endYear else null
            else -> year
        }

    /** What is wrong with this date, or an empty list if it is valid. */
    fun problems(): List<String> = buildList {
        addAll(partProblems("", year, month, day))
        addAll(partProblems("end", endYear, endMonth, endDay))

        when (qualifier) {
            DateQualifier.BETWEEN ->
                if (year == null || endYear == null) add("BETWEEN needs a year at both ends")
            DateQualifier.FROM_TO ->
                if (year == null && endYear == null) add("FROM_TO needs a year at one end at least")
            else -> if (hasEnd) add("only BETWEEN and FROM_TO can have an end date")
        }

        if (year != null && endYear != null && compareParts(year, month, day, endYear, endMonth, endDay) > 0) {
            add("the end date is before the start date")
        }
    }

    private fun partProblems(prefix: String, y: Int?, m: Int?, d: Int?): List<String> {
        val name = { field: String -> if (prefix.isEmpty()) field else prefix + field.replaceFirstChar(Char::uppercase) }
        return buildList {
            if (m != null && y == null) add("${name("month")} without ${name("year")}")
            if (d != null && m == null) add("${name("day")} without ${name("month")}")
            if (m != null && m !in 1..12) add("${name("month")} $m is not 1-12")
            if (y != null && m != null && m in 1..12 && d != null) {
                val max = daysInMonth(y, m, calendar)
                if (d !in 1..max) add("${name("day")} $d is not 1-$max")
            }
        }
    }
}

/** Days in a month. Julian leap years are every fourth year; Gregorian ones skip 1900, 2100… */
fun daysInMonth(year: Int, month: Int, calendar: DateCalendar): Int = when (month) {
    2 -> if (isLeapYear(year, calendar)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

fun isLeapYear(year: Int, calendar: DateCalendar): Boolean = when (calendar) {
    DateCalendar.JULIAN -> year.mod(4) == 0
    DateCalendar.GREGORIAN -> year.mod(4) == 0 && (year.mod(100) != 0 || year.mod(400) == 0)
}

/** Compares two partial dates as far as both are known; unknown parts count as equal. */
private fun compareParts(y1: Int, m1: Int?, d1: Int?, y2: Int, m2: Int?, d2: Int?): Int {
    if (y1 != y2) return y1.compareTo(y2)
    if (m1 == null || m2 == null) return 0
    if (m1 != m2) return m1.compareTo(m2)
    if (d1 == null || d2 == null) return 0
    return d1.compareTo(d2)
}
