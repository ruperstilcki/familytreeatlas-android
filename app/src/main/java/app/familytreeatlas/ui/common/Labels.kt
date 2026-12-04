package app.familytreeatlas.ui.common

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import app.familytreeatlas.FamilyTreeAtlasApp
import app.familytreeatlas.R
import app.familytreeatlas.core.chart.BoxText
import app.familytreeatlas.core.kinship.ConnectionStep
import app.familytreeatlas.core.kinship.StepKind
import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.DateQualifier
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.SiblingKind
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.fullName

/**
 * Display text for model values in the current language. Usable outside composition (exports).
 *
 * Dates are shown in [calendar], the one chosen in the settings (SPEC §5.2): a date stored in
 * the other calendar is converted, and with the Julian calendar on, [calendarNote] goes under
 * every date.
 *
 * [graves] is the "grave location" setting: when it is off, burial places (graves) are not shown.
 */
class Labels(
    private val res: Resources,
    val calendar: DateCalendar = DateCalendar.GREGORIAN,
    val graves: Boolean = false,
) {
    private val months = res.getStringArray(R.array.months_short)

    val julian: Boolean get() = calendar == DateCalendar.JULIAN

    fun date(d: GenDate?): String = if (d == null) "" else format(d.inCalendar(calendar), forInput = false)

    /**
     * Text for a date field: what was typed, when the date is in [calendar] already; otherwise
     * the same day in [calendar], written so that the date field reads it back.
     */
    fun dateInput(d: GenDate?): String {
        if (d == null) return ""
        val text = d.text?.takeIf { it.isNotBlank() }
        if (text != null && (d.calendar == calendar || !d.hasParts)) return text
        return format(d.inCalendar(calendar), forInput = true)
    }

    /** The reminder under a date when dates are in the Julian calendar, or `null`. */
    fun calendarNote(d: GenDate?): String? = if (julian && d != null && d.hasParts) res.getString(R.string.date_julian_note) else null

    /** [text] with the calendar reminder after it, where it cannot go under each date (CSV headers, chart subtitles). */
    fun withCalendarNote(text: String): String = if (julian) res.getString(R.string.date_with_julian_note, text) else text

    private fun format(d: GenDate, forInput: Boolean): String {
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
        return when (d.qualifier) {
            DateQualifier.EXACT -> start
            DateQualifier.ABOUT -> start?.let { res.getString(R.string.date_about, it) }
            DateQualifier.ESTIMATED -> start?.let { res.getString(R.string.date_estimated, it) }
            DateQualifier.CALCULATED -> start?.let { res.getString(R.string.date_calculated, it) }
            DateQualifier.BEFORE -> start?.let { res.getString(R.string.date_before, it) }
            DateQualifier.AFTER -> start?.let { res.getString(R.string.date_after, it) }
            DateQualifier.BETWEEN -> if (start != null && end != null) res.getString(R.string.date_between, start, end) else null
            DateQualifier.FROM_TO -> when {
                // "1900 – 1910" would be read as "between": a field gets "from 1900 until 1910".
                start != null && end != null && forInput -> res.getString(R.string.date_from, start) + " " + res.getString(R.string.date_to, end)
                start != null && end != null -> res.getString(R.string.date_from_to, start, end)
                start != null -> res.getString(R.string.date_from, start)
                end != null -> res.getString(R.string.date_to, end)
                else -> null
            }
        } ?: d.text.orEmpty()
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

    private fun year(date: GenDate?): String? {
        val d = date?.inCalendar(calendar) ?: return null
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

    /** "Brother", "Half-sister (same father)"…, by the sibling's sex. */
    fun sibling(kind: SiblingKind, sex: Sex): String = res.getString(
        when (kind) {
            SiblingKind.FULL -> when (sex) { Sex.M -> R.string.sibling_brother; Sex.F -> R.string.sibling_sister; else -> R.string.sibling_any }
            SiblingKind.HALF_FATHER -> when (sex) { Sex.M -> R.string.half_brother_father; Sex.F -> R.string.half_sister_father; else -> R.string.half_sibling_father }
            SiblingKind.HALF_MOTHER -> when (sex) { Sex.M -> R.string.half_brother_mother; Sex.F -> R.string.half_sister_mother; else -> R.string.half_sibling_mother }
            SiblingKind.HALF -> when (sex) { Sex.M -> R.string.half_brother; Sex.F -> R.string.half_sister; else -> R.string.half_sibling }
        },
    )

    /** "father", "sister", "wife"…: who the next person on a connection path is, by their sex (SPEC §6). */
    fun step(kind: StepKind, sex: Sex, familyType: FamilyType?): String = res.getString(
        when (kind) {
            StepKind.PARENT -> when (sex) { Sex.M -> R.string.step_father; Sex.F -> R.string.step_mother; else -> R.string.step_parent }
            StepKind.CHILD -> when (sex) { Sex.M -> R.string.step_son; Sex.F -> R.string.step_daughter; else -> R.string.step_child }
            StepKind.SIBLING -> when (sex) { Sex.M -> R.string.step_brother; Sex.F -> R.string.step_sister; else -> R.string.step_sibling }
            StepKind.SPOUSE -> if (familyType == FamilyType.PARTNERS || familyType == FamilyType.ENGAGED) {
                if (sex == Sex.F) R.string.step_partner_f else R.string.step_partner_m
            } else {
                when (sex) { Sex.M -> R.string.step_husband; Sex.F -> R.string.step_wife; else -> R.string.step_spouse }
            }
        },
    )

    /** "Marko › father Petar › sister Mara › daughter Ana": a connection path in words. */
    fun connectionPath(index: TreeIndex, steps: List<ConnectionStep>): String {
        if (steps.isEmpty()) return ""
        val next = steps.map { st ->
            val p = index.person(st.toId)
            step(st.kind, p?.sex ?: Sex.U, index.families[st.familyId]?.type) + " " + name(p)
        }
        return (listOf(name(index.person(steps.first().fromId))) + next).joinToString(" › ")
    }

    /** "Godfather", "Wedding witness"…: what a kum is, by the kum's sex. */
    fun kum(role: AssociationRole, sex: Sex): String = res.getString(
        when (role) {
            AssociationRole.GODPARENT -> when (sex) { Sex.M -> R.string.godfather; Sex.F -> R.string.godmother; else -> R.string.godparent }
            AssociationRole.WEDDING_WITNESS -> if (sex == Sex.F) R.string.wedding_witness_f else R.string.wedding_witness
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

    /** Whether [p]'s grave is shown: grave locations are on, and not turned off for this person (SPEC §5.2). */
    fun showsGrave(p: Person?): Boolean = graves && p?.graveHidden != true

    /** Whether the place of [e] is shown; a burial's place is the grave, see [showsGrave]. */
    fun showsPlace(e: Event, index: TreeIndex): Boolean = e.type != EventType.BURIAL || showsGrave(index.person(e.ownerId))

    /**
     * "15. 3. 1890, Topola": date and place of an event, whichever are known. A hidden grave is
     * left out, unless [allPlaces] (merging compares everything stored).
     */
    fun dateAndPlace(e: Event?, index: TreeIndex, allPlaces: Boolean = false): String {
        if (e == null) return ""
        val place = e.placeId?.takeIf { allPlaces || showsPlace(e, index) }?.let { index.places[it] }
        return listOf(date(e.date), place(place)).filter { it.isNotEmpty() }.joinToString(", ")
    }
}

/** Labels for the current language and the settings (calendar, grave locations); a new one when any changes. */
@Composable
fun rememberLabels(): Labels {
    val resources = LocalResources.current
    val settings = (LocalContext.current.applicationContext as FamilyTreeAtlasApp).container.settings
    val calendar by settings.calendar.collectAsState()
    val graves by settings.graveLocations.collectAsState()
    return remember(resources, calendar, graves) { Labels(resources, calendar, graves) }
}
