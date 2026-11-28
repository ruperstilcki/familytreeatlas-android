package app.familytreeatlas.ui.common

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import app.familytreeatlas.R
import app.familytreeatlas.core.chart.BoxText
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.DateQualifier
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.fullName

/** Display text for model values in the current language. Usable outside composition (exports). */
class Labels(private val res: Resources) {
    private val months = res.getStringArray(R.array.months_short)

    fun date(d: GenDate?): String {
        if (d == null) return ""
        fun part(y: Int?, m: Int?, day: Int?): String? {
            if (y == null) return null
            val month = m?.takeIf { it in 1..12 }
            val name = month?.let { months[it - 1] }.orEmpty()
            return when {
                month != null && day != null -> pattern(R.string.date_ymd, day, month, y, name)
                month != null -> pattern(R.string.date_ym, null, month, y, name)
                else -> pattern(R.string.date_y, null, null, y, name)
            }
        }
        val start = part(d.year, d.month, d.day)
        val end = part(d.endYear, d.endMonth, d.endDay)
        val text = when (d.qualifier) {
            DateQualifier.EXACT -> start
            DateQualifier.ABOUT -> start?.let { res.getString(R.string.date_about, it) }
            DateQualifier.ESTIMATED -> start?.let { res.getString(R.string.date_estimated, it) }
            DateQualifier.CALCULATED -> start?.let { res.getString(R.string.date_calculated, it) }
            DateQualifier.BEFORE -> start?.let { res.getString(R.string.date_before, it) }
            DateQualifier.AFTER -> start?.let { res.getString(R.string.date_after, it) }
            DateQualifier.BETWEEN -> if (start != null && end != null) res.getString(R.string.date_between, start, end) else null
            DateQualifier.FROM_TO -> when {
                start != null && end != null -> res.getString(R.string.date_from_to, start, end)
                start != null -> res.getString(R.string.date_from, start)
                end != null -> res.getString(R.string.date_to, end)
                else -> null
            }
        } ?: return d.text.orEmpty()
        return if (d.calendar == DateCalendar.JULIAN) res.getString(R.string.date_julian_mark, text) else text
    }

    /** Fills a date pattern such as `{d}. {m}. {y}.` (not a format string: languages use different parts). */
    private fun pattern(id: Int, day: Int?, month: Int?, year: Int, monthName: String): String =
        res.getString(id).replace("{d}", day?.toString().orEmpty()).replace("{m}", month?.toString().orEmpty())
            .replace("{mon}", monthName).replace("{y}", year.toString())

    /** Short years for a tree box: `1890 – 1950`, `∗ 1890`, `† 1950`, with `~` for uncertain years. */
    fun lifeSpan(index: TreeIndex, personId: String): String {
        val birth = index.birth(personId)
        val death = index.death(personId)
        val b = year(birth?.date)
        val d = year(death?.date)
        return when {
            b != null && d != null -> "$b – $d"
            b != null && death != null -> "$b – †"
            b != null -> "∗ $b"
            d != null -> "† $d"
            death != null -> "†"
            else -> ""
        }
    }

    private fun year(d: GenDate?): String? {
        if (d == null) return null
        val y = d.year ?: d.endYear ?: return null
        return if (d.qualifier != DateQualifier.EXACT) "~$y" else "$y"
    }

    fun name(p: Person?): String = p?.fullName ?: res.getString(R.string.person_unnamed)

    /** The three lines of a chart box, as on screen. */
    fun box(index: TreeIndex, personId: String): BoxText {
        val p = index.person(personId)
        val given = p?.givenNames?.takeIf { it.isNotBlank() } ?: if (p?.surname.isNullOrBlank()) name(p) else ""
        return BoxText(given, p?.surname.orEmpty(), lifeSpan(index, personId), p?.sex ?: Sex.U)
    }

    fun eventType(e: Event): String = e.customType?.takeIf { e.type == EventType.CUSTOM } ?: eventType(e.type)

    fun eventType(type: EventType): String = res.getString(
        when (type) {
            EventType.BIRTH -> R.string.event_birth
            EventType.BAPTISM -> R.string.event_baptism
            EventType.DEATH -> R.string.event_death
            EventType.BURIAL -> R.string.event_burial
            EventType.MARRIAGE -> R.string.event_marriage
            EventType.DIVORCE -> R.string.event_divorce
            EventType.OCCUPATION -> R.string.event_occupation
            EventType.RESIDENCE -> R.string.event_residence
            EventType.CUSTOM -> R.string.event_custom
        },
    )

    fun familyType(type: FamilyType): String = res.getString(
        when (type) {
            FamilyType.MARRIED -> R.string.family_married
            FamilyType.PARTNERS -> R.string.family_partners
            FamilyType.ENGAGED -> R.string.family_engaged
            FamilyType.UNKNOWN -> R.string.family_unknown
        },
    )

    fun sex(sex: Sex): String = res.getString(
        when (sex) {
            Sex.M -> R.string.sex_male
            Sex.F -> R.string.sex_female
            Sex.X -> R.string.sex_other
            Sex.U -> R.string.sex_unknown
        },
    )

    /** "Topola, Šumadija, Srbija": the place and whichever higher levels are known. */
    fun place(p: Place?): String =
        p?.let { listOfNotNull(it.name, it.municipality?.takeIf { m -> m != it.name }, it.district, it.country).joinToString(", ") }.orEmpty()

    /** "15. 3. 1890, Topola": date and place of an event, whichever are known. */
    fun dateAndPlace(e: Event?, index: TreeIndex): String =
        if (e == null) "" else listOf(date(e.date), place(e.placeId?.let { index.places[it] })).filter { it.isNotEmpty() }.joinToString(", ")
}

@Composable
fun rememberLabels(): Labels {
    val resources = LocalResources.current
    return remember(resources) { Labels(resources) }
}
