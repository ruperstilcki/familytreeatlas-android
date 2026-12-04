package app.familytreeatlas.core.io

import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.fullName

/** Column titles in the user's language, in [CsvExport.COLUMNS] order. */
data class CsvHeaders(
    val id: String, val givenNames: String, val surname: String, val birthSurname: String, val nickname: String,
    val sex: String, val birthDate: String, val birthPlace: String, val deathDate: String, val deathPlace: String,
    val parent1: String, val parent2: String, val partners: String,
) {
    fun all() = listOf(id, givenNames, surname, birthSurname, nickname, sex, birthDate, birthPlace, deathDate, deathPlace, parent1, parent2, partners)
}

/**
 * A table of persons for spreadsheets (SPEC §8): one row per living record, RFC 4180 quoting,
 * CRLF line ends. Dates and places are formatted by the caller in the user's language, and
 * [persons]' `placeShown` leaves out places the user does not show (a hidden grave, SPEC §5.2).
 */
object CsvExport {
    const val COLUMNS = 13

    fun persons(
        tree: TreeFile,
        headers: CsvHeaders,
        sex: (Sex) -> String,
        date: (GenDate?) -> String,
        place: (Place?) -> String,
        placeShown: (Event) -> Boolean = { true },
    ): String {
        val index = TreeIndex(tree)
        fun placeOf(e: Event?) = place(e?.takeIf(placeShown)?.placeId?.let { index.places[it] })
        val rows = mutableListOf(headers.all())
        for (p in tree.persons) {
            if (p.deleted) continue
            val birth = index.birth(p.id)
            val death = index.death(p.id)
            val (parent1, parent2) = index.parents(p.id)
            val partners = index.familiesAsPartner(p.id).mapNotNull { index.spouse(it, p.id)?.fullName }
            rows += listOf(
                p.id, p.givenNames.orEmpty(), p.surname.orEmpty(), p.birthSurname.orEmpty(), p.nickname.orEmpty(), sex(p.sex),
                date(birth?.date), placeOf(birth),
                date(death?.date), placeOf(death),
                parent1?.fullName.orEmpty(), parent2?.fullName.orEmpty(), partners.joinToString("; "),
            )
        }
        return rows.joinToString("") { row -> row.joinToString(",", transform = ::quote) + "\r\n" }
    }

    /** Quotes a field when it holds a comma, quote or line break (RFC 4180). A leading `=`, `+`,
     * `-` or `@` is prefixed with `'` so spreadsheets do not run it as a formula. */
    internal fun quote(field: String): String {
        val safe = if (field.isNotEmpty() && field[0] in "=+-@") "'$field" else field
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
