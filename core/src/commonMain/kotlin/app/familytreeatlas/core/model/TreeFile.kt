package app.familytreeatlas.core.model

import app.familytreeatlas.core.FORMAT_VERSION
import app.familytreeatlas.core.canReadFormat
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

@Serializable
data class Tree(
    val id: String,
    val name: String,
    /** The "home" person the tree view centers on (SPEC §6). */
    val homePersonId: String? = null,
)

/**
 * Decisions from earlier merges (SPEC §9.4), so the next file from the same person only brings
 * what is new. Keys for "their" persons are their record IDs or `uid:<GEDCOM _UID>`.
 */
@Serializable
data class MergeMemory(
    /** Their person key -> my person ID. */
    val identities: Map<String, String> = emptyMap(),
    /** "Not the same person" decisions, as `theirKey|myPersonId`. */
    val notSame: List<String> = emptyList(),
)

/** A person who edits the tree. Records point here through [Record.contributor]. */
@Serializable
data class Contributor(
    /** Local user ID, a UUID made once per installation. */
    val id: String,
    val displayName: String,
)

/**
 * Everything in one tree: the content of `tree.json` (SPEC §5.3) in `.fta.zip` and on Drive.
 * Deleted records are included as tombstones.
 */
@Serializable
data class TreeFile @OptIn(ExperimentalSerializationApi::class) constructor(
    @EncodeDefault val formatVersion: Int = FORMAT_VERSION,
    val tree: Tree,
    val contributors: List<Contributor> = emptyList(),
    val persons: List<Person> = emptyList(),
    val families: List<Family> = emptyList(),
    val familyChildren: List<FamilyChild> = emptyList(),
    val events: List<Event> = emptyList(),
    val places: List<Place> = emptyList(),
    val media: List<Media> = emptyList(),
    val notes: List<Note> = emptyList(),
    /** Kumovi (SPEC §5.2). */
    val associations: List<Association> = emptyList(),
    /** Top-level GEDCOM records the model does not use (sources, repositories…), kept as text. */
    val gedcomRecords: List<String> = emptyList(),
    /** What earlier merges into this tree decided (SPEC §9.4). */
    val mergeMemory: MergeMemory? = null,
) {
    /** All records, of every type. */
    val records: Sequence<Record>
        get() = sequenceOf(persons, families, familyChildren, events, places, media, notes, associations).flatten()
}

/** `tree.json` could not be read. */
open class TreeFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** `tree.json` is from a newer app version (or is not a valid version). The user must update the app. */
class UnsupportedFormatVersionException(val version: Int) :
    TreeFormatException("Unsupported tree format version $version (this app reads 1..$FORMAT_VERSION)")

/**
 * Reads and writes `tree.json`.
 *
 * Unknown fields are ignored when reading. That is safe only because every change to the format
 * raises [FORMAT_VERSION], and older apps refuse newer versions instead of dropping data they
 * don't understand (SPEC §2, "nothing is deleted silently").
 */
object TreeJson {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        // Leave out nulls and default values, so files stay small; reading restores them.
        explicitNulls = false
        encodeDefaults = false
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun encode(file: TreeFile): String = json.encodeToString(TreeFile.serializer(), file)

    /** @throws TreeFormatException if the text is not a tree this app can read. */
    fun decode(text: String): TreeFile {
        val root = try {
            json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            throw TreeFormatException("Not valid JSON: ${e.message}", e)
        }
        if (root !is JsonObject) throw TreeFormatException("tree.json must be a JSON object")
        val version = (root["formatVersion"] as? JsonPrimitive)?.intOrNull
            ?: throw TreeFormatException("formatVersion is missing")
        if (!canReadFormat(version)) throw UnsupportedFormatVersionException(version)

        return try {
            json.decodeFromJsonElement(TreeFile.serializer(), root)
        } catch (e: SerializationException) {
            throw TreeFormatException("Invalid tree.json: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw TreeFormatException("Invalid tree.json: ${e.message}", e)
        }
    }
}
