package app.familytreeatlas.ui.person

import app.familytreeatlas.core.geo.LatLng
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.isLiving
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.core.text.normalizeName

/**
 * A place typed by the user: [currentId] while its name is still the same, else an existing place
 * with the same name (any script), else a new one. A place without coordinates is preferred:
 * one with coordinates is usually a grave.
 */
fun resolvePlace(text: String, file: TreeFile, editor: TreeEditor, currentId: String? = null): Pair<String?, Place?> {
    val name = text.trim()
    if (name.isEmpty()) return null to null
    val key = normalizeName(name)
    val same = file.places.filter { !it.deleted && normalizeName(it.name) == key }
    (same.firstOrNull { it.id == currentId } ?: same.firstOrNull { it.lat == null } ?: same.firstOrNull())?.let { return it.id to null }
    val place = editor.place(name)
    return place.id to place
}

/**
 * Creates, changes or removes an event from a simple date + place form (birth on the person form,
 * marriage on the partnership form); [date] comes from the form's date field. An existing event
 * with a description is kept even when date and place are cleared.
 */
fun upsertEvent(
    existing: Event?,
    ownerId: String,
    type: EventType,
    date: GenDate?,
    placeText: String,
    file: TreeFile,
    editor: TreeEditor,
): List<Record> {
    val (placeId, newPlace) = resolvePlace(placeText, file, editor, existing?.placeId)
    val out = mutableListOf<Record>()
    newPlace?.let { out += it }
    when {
        existing == null && date == null && placeId == null -> Unit
        existing == null -> out += editor.event(ownerId, type, date, placeId)
        date == null && placeId == null && existing.description == null -> out += editor.deleted(existing)
        existing.date != date || existing.placeId != placeId -> out += editor.touch(existing.copy(date = date, placeId = placeId))
    }
    return out
}

/**
 * The death date of a person marked as deceased. The form has no death place, so the event keeps
 * its place; clearing the date keeps the event too (the person still died, date unknown).
 */
fun setDeathDate(existing: Event?, ownerId: String, date: GenDate?, editor: TreeEditor): List<Record> = when {
    existing == null && date == null -> emptyList()
    existing == null -> listOf(editor.event(ownerId, EventType.DEATH, date))
    existing.date != date -> listOf(editor.touch(existing.copy(date = date)))
    else -> emptyList()
}

/**
 * Sets the grave on a person's burial (SPEC §5.2): [cemetery] is the burial place and [grave] the
 * coordinates of the grave on that place. A blank [cemetery] removes the grave; a burial left
 * with no date, place or description is removed too.
 *
 * Coordinates belong to one grave, so the burial's place is changed in place only when no other
 * event uses it. Otherwise a place with the same name and coordinates is used, or a new one.
 */
fun upsertGrave(
    burial: Event?,
    ownerId: String,
    cemetery: String,
    grave: LatLng?,
    file: TreeFile,
    editor: TreeEditor,
): List<Record> {
    val name = cemetery.trim()
    val out = mutableListOf<Record>()
    if (name.isEmpty()) {
        when {
            burial == null || burial.placeId == null -> Unit
            burial.date == null && burial.description == null -> out += editor.deleted(burial)
            else -> out += editor.touch(burial.copy(placeId = null))
        }
        return out
    }

    val key = normalizeName(name)
    val current = burial?.placeId?.let { id -> file.places.firstOrNull { it.id == id && !it.deleted } }
    val shared = current != null && file.events.any { !it.deleted && it.placeId == current.id && it.id != burial?.id }
    val sameName = current != null && normalizeName(current.name) == key
    val placeId = when {
        current != null && sameName && current.lat == grave?.lat && current.lng == grave?.lng -> current.id
        current != null && !shared && (sameName || grave != null) -> {
            out += editor.touch(current.copy(name = if (sameName) current.name else name, lat = grave?.lat, lng = grave?.lng))
            current.id
        }
        else -> file.places.firstOrNull { !it.deleted && normalizeName(it.name) == key && it.lat == grave?.lat && it.lng == grave?.lng }?.id
            ?: editor.place(name).copy(lat = grave?.lat, lng = grave?.lng)
                .let { p -> current?.takeIf { sameName }?.let { p.copy(municipality = it.municipality, district = it.district, country = it.country) } ?: p }
                .also { out += it }.id
    }
    when {
        burial == null -> out += editor.event(ownerId, EventType.BURIAL, placeId = placeId)
        burial.placeId != placeId -> out += editor.touch(burial.copy(placeId = placeId))
    }
    return out
}

/**
 * Makes [person] count as living or not, as the person form says (SPEC §5.2), with as few changes
 * as possible. Returns the person's `living` value and the records to add: [records] are the
 * form's other changes, [file] the tree before them.
 *
 * - [deceased] `null` changes nothing: the user's own value stays, or the automatic rule decides.
 * - The user's own value stays while it agrees, and so does the automatic rule (`null`).
 * - A deceased person with nothing that says so gets a death without a date (GEDCOM `DEAT Y`).
 * - A living person the rule takes for dead is marked living by hand. A death or burial on record
 *   stays (nothing is deleted); it is not shown while the person is marked living.
 */
fun livingStatus(
    person: Person,
    deceased: Boolean?,
    records: List<Record>,
    file: TreeFile,
    editor: TreeEditor,
    currentYear: Int,
): Pair<Boolean?, List<Record>> {
    if (deceased == null) return person.living to emptyList()
    val wanted = !deceased
    var events = file.withRecords(records).events
    fun counts(living: Boolean?) = isLiving(person.copy(living = living), events, currentYear)

    if (counts(person.living) == wanted) return person.living to emptyList()
    val added = mutableListOf<Record>()
    if (deceased && counts(null)) {
        added += editor.event(person.id, EventType.DEATH)
        events = file.withRecords(records + added).events
    }
    return (if (counts(null) == wanted) null else wanted) to added
}
