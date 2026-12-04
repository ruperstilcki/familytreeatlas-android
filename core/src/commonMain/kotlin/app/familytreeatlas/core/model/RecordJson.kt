package app.familytreeatlas.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

/**
 * One record as compact JSON, with its kind stored separately. Used where records are stored or
 * merged one at a time (the Android database, later sync), in the same form as in `tree.json`.
 */
object RecordJson {
    const val PERSON = "person"
    const val FAMILY = "family"
    const val FAMILY_CHILD = "familyChild"
    const val EVENT = "event"
    const val PLACE = "place"
    const val MEDIA = "media"
    const val NOTE = "note"
    const val ASSOCIATION = "association"

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = false
    }

    fun kind(record: Record): String = when (record) {
        is Person -> PERSON
        is Family -> FAMILY
        is FamilyChild -> FAMILY_CHILD
        is Event -> EVENT
        is Place -> PLACE
        is Media -> MEDIA
        is Note -> NOTE
        is Association -> ASSOCIATION
    }

    fun encode(record: Record): String = when (record) {
        is Person -> json.encodeToString(Person.serializer(), record)
        is Family -> json.encodeToString(Family.serializer(), record)
        is FamilyChild -> json.encodeToString(FamilyChild.serializer(), record)
        is Event -> json.encodeToString(Event.serializer(), record)
        is Place -> json.encodeToString(Place.serializer(), record)
        is Media -> json.encodeToString(Media.serializer(), record)
        is Note -> json.encodeToString(Note.serializer(), record)
        is Association -> json.encodeToString(Association.serializer(), record)
    }

    /** @throws IllegalArgumentException for an unknown kind or invalid JSON. */
    fun decode(kind: String, text: String): Record = when (kind) {
        PERSON -> json.decodeFromString(Person.serializer(), text)
        FAMILY -> json.decodeFromString(Family.serializer(), text)
        FAMILY_CHILD -> json.decodeFromString(FamilyChild.serializer(), text)
        EVENT -> json.decodeFromString(Event.serializer(), text)
        PLACE -> json.decodeFromString(Place.serializer(), text)
        MEDIA -> json.decodeFromString(Media.serializer(), text)
        NOTE -> json.decodeFromString(Note.serializer(), text)
        ASSOCIATION -> json.decodeFromString(Association.serializer(), text)
        else -> throw IllegalArgumentException("Unknown record kind $kind")
    }

    /** Builds a tree from its header (tree and contributors) and records in any order. */
    fun assemble(header: TreeFile, records: Iterable<Record>): TreeFile {
        val list = records.toList()
        return header.copy(
            persons = list.filterIsInstance<Person>(),
            families = list.filterIsInstance<Family>(),
            familyChildren = list.filterIsInstance<FamilyChild>(),
            events = list.filterIsInstance<Event>(),
            places = list.filterIsInstance<Place>(),
            media = list.filterIsInstance<Media>(),
            notes = list.filterIsInstance<Note>(),
            associations = list.filterIsInstance<Association>(),
        )
    }
}

/** The tree without its records: what is stored apart from them. */
val TreeFile.header: TreeFile
    get() = copy(
        persons = emptyList(), families = emptyList(), familyChildren = emptyList(), events = emptyList(),
        places = emptyList(), media = emptyList(), notes = emptyList(), associations = emptyList(),
    )
