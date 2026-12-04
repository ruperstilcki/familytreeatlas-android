package app.familytreeatlas.core.date

import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.DateQualifier
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.text.foldText

/**
 * Reads a date as a person types it, in English or Serbian (Latin or Cyrillic):
 * `1890`, `15.3.1890.`, `15. III 1890.`, `15 March 1890`, `1890-03-15`, `oko 1890`, `~1890`,
 * `1890?`, `pre 1900`, `posle 1900`, `između 1880 i 1885`, `1880-1885`, `od 1900 do 1910`,
 * `do 1910`, and GEDCOM text such as `ABT @#DJULIAN@ 1890`. Dates as the app shows them
 * (`proc. 1890.`, `until 1910`) are read back too.
 *
 * Returns `null` for blank input. Text that is not understood gives a [GenDate] with only
 * [GenDate.text]; check [GenDate.problems] for dates like 30 February.
 *
 * @param calendar the calendar chosen in the UI; GEDCOM text that names a calendar keeps its own.
 */
fun parseDateInput(text: String, calendar: DateCalendar = DateCalendar.GREGORIAN): GenDate? {
    val original = text.trim()
    if (original.isEmpty()) return null
    DateInputParser(original).parse()?.let { return it.copy(calendar = calendar, text = original) }

    val gedcom = GedcomDates.parse(original)
    if (gedcom.year == null && gedcom.endYear == null) return GenDate(text = original, calendar = calendar)
    val namesCalendar = original.uppercase().let { "JULIAN" in it || "GREGORIAN" in it }
    return if (namesCalendar) gedcom else gedcom.copy(calendar = calendar)
}

private class DateInputParser(original: String) {
    private val tokens: MutableList<String>
    private var qualifier = DateQualifier.EXACT

    init {
        var s = original
        if (s.startsWith("~") || s.startsWith("≈")) { qualifier = DateQualifier.ABOUT; s = s.substring(1) }
        if (s.endsWith("?")) { qualifier = DateQualifier.ABOUT; s = s.dropLast(1) }
        tokens = foldText(s).split(' ').filter { it.isNotEmpty() }.toMutableList()
    }

    fun parse(): GenDate? {
        val first = tokens.firstOrNull() ?: return null
        if (first in TO) { // "do 1910": until
            if (qualifier != DateQualifier.EXACT) return null
            tokens.removeAt(0)
            val end = value(tokens) ?: return null
            return GenDate(DateQualifier.FROM_TO, endYear = end.year, endMonth = end.month, endDay = end.day)
        }
        QUALIFIERS[first]?.let { q ->
            if (qualifier != DateQualifier.EXACT && q != qualifier) return null
            tokens.removeAt(0)
            qualifier = q
        }
        val (start, end) = when (qualifier) {
            DateQualifier.BETWEEN -> range(AND) ?: return null
            DateQualifier.FROM_TO -> if (tokens.any { it in TO }) range(TO) ?: return null else (value(tokens) ?: return null) to null
            DateQualifier.EXACT ->
                if (tokens.size == 2 && tokens.all { it.length == 4 && it.all(Char::isDigit) }) {
                    // "1880-1885" is a range.
                    qualifier = DateQualifier.BETWEEN
                    Part(tokens[0].toInt(), null, null) to Part(tokens[1].toInt(), null, null)
                } else {
                    (value(tokens) ?: return null) to null
                }
            else -> (value(tokens) ?: return null) to null
        }
        return GenDate(qualifier, start.year, start.month, start.day, end?.year, end?.month, end?.day)
    }

    /** Splits at a separator word. "i" is also the Roman month I, so every position is tried. */
    private fun range(separators: Set<String>): Pair<Part, Part>? {
        for (at in tokens.indices) {
            if (tokens[at] !in separators || at == 0) continue
            val a = value(tokens.subList(0, at)) ?: continue
            val b = value(tokens.subList(at + 1, tokens.size)) ?: continue
            return a to b
        }
        return null
    }

    private class Part(val year: Int, val month: Int?, val day: Int?)

    /** One date: `d m y`, `m y`, `y`, `y m d`, `y m`, `d month y`, `month d y`. All tokens must be used. */
    private fun value(t: List<String>): Part? {
        val nums = t.map { it.toIntOrNull() }
        fun year(i: Int) = nums[i]?.takeIf { it > 0 && t[i].length in 3..4 }
        fun day(i: Int) = nums[i]?.takeIf { it in 1..31 && t[i].length <= 2 }
        fun month(i: Int) = MONTHS[t[i]] ?: nums[i]?.takeIf { it in 1..12 && t[i].length <= 2 }
        return when (t.size) {
            1 -> year(0)?.let { Part(it, null, null) }
            2 -> {
                val y = year(1)
                val m = month(0)
                if (y != null && m != null) Part(y, m, null)
                else year(0)?.let { y0 -> month(1)?.let { Part(y0, it, null) } } // 1890-03
            }
            3 -> {
                val iso = year(0)?.let { y -> month(1)?.let { m -> day(2)?.let { d -> Part(y, m, d) } } }
                iso ?: year(2)?.let { y ->
                    day(0)?.let { d -> month(1)?.let { m -> Part(y, m, d) } }
                        ?: MONTHS[t[0]]?.let { m -> day(1)?.let { d -> Part(y, m, d) } } // March 15 1890
                }
            }
            else -> null
        }
    }

    companion object {
        val AND = setOf("and", "i")
        val TO = setOf("to", "until", "do")

        val QUALIFIERS: Map<String, DateQualifier> = buildMap {
            listOf("abt", "about", "approx", "approximately", "circa", "ca", "cca", "c", "oko", "otprilike", "priblizno")
                .forEach { put(it, DateQualifier.ABOUT) }
            listOf("est", "estimated", "procena", "procenjeno", "proc").forEach { put(it, DateQualifier.ESTIMATED) }
            listOf("cal", "calc", "calculated", "izracunato", "izrac").forEach { put(it, DateQualifier.CALCULATED) }
            listOf("bef", "before", "pre", "pred").forEach { put(it, DateQualifier.BEFORE) }
            listOf("aft", "after", "posle", "nakon").forEach { put(it, DateQualifier.AFTER) }
            listOf("bet", "between", "izmedju").forEach { put(it, DateQualifier.BETWEEN) }
            listOf("from", "od").forEach { put(it, DateQualifier.FROM_TO) }
        }

        /** English and Serbian month names and abbreviations, and Roman numerals (15. III 1890.). */
        val MONTHS: Map<String, Int> = buildMap {
            listOf(
                listOf("jan", "january", "januar", "i"),
                listOf("feb", "february", "februar", "ii"),
                listOf("mar", "march", "mart", "iii"),
                listOf("apr", "april", "iv"),
                listOf("may", "maj", "v"),
                listOf("jun", "june", "juni", "vi"),
                listOf("jul", "july", "juli", "vii"),
                listOf("aug", "august", "avg", "avgust", "viii"),
                listOf("sep", "sept", "september", "septembar", "ix"),
                listOf("oct", "october", "okt", "oktobar", "x"),
                listOf("nov", "november", "novembar", "xi"),
                listOf("dec", "december", "decembar", "xii"),
            ).forEachIndexed { i, words -> words.forEach { put(it, i + 1) } }
        }
    }
}
