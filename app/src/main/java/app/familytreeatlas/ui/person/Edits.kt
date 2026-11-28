package app.familytreeatlas.ui.person

import app.familytreeatlas.core.date.parseDateInput
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.text.normalizeName

/** A place typed by the user: an existing place with the same name (any script), or a new one. */
fun resolvePlace(text: String, file: TreeFile, editor: TreeEditor): Pair<String?, Place?> {
    val name = text.trim()
    if (name.isEmpty()) return null to null
    val key = normalizeName(name)
    file.places.firstOrNull { !it.deleted && normalizeName(it.name) == key }?.let { return it.id to null }
    val place = editor.place(name)
    return place.id to place
}

fun parseDate(text: String, julian: Boolean): GenDate? =
    parseDateInput(text, if (julian) DateCalendar.JULIAN else DateCalendar.GREGORIAN)

/** Text to show in a date field for an existing date: what the user typed, as typed. */
fun GenDate?.inputText(): String = this?.text.orEmpty()

/**
 * Creates, changes or removes an event from a simple date + place form (birth and death on the
 * person form, marriage on the partnership form). An existing event with a description is kept
 * even when date and place are cleared.
 */
fun upsertEvent(
    existing: Event?,
    ownerId: String,
    type: EventType,
    dateText: String,
    julian: Boolean,
    placeText: String,
    file: TreeFile,
    editor: TreeEditor,
): List<Record> {
    val date = parseDate(dateText, julian)
    val (placeId, newPlace) = resolvePlace(placeText, file, editor)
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
