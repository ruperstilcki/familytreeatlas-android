package app.familytreeatlas.core.model

/**
 * Fields every stored record has (SPEC §5.1).
 *
 * Records are never removed. Deleting sets [deleted] (a tombstone), so the deletion can travel
 * through sync and merge.
 */
sealed interface Record {
    /** UUID v4 as lowercase text ([newId]). Globally unique, never changes. */
    val id: String

    /** When the record was created, as a [canonical timestamp][formatTimestamp]. */
    val createdAt: String

    /** When the record was last changed, as a [canonical timestamp][formatTimestamp]. */
    val updatedAt: String

    /** Tombstone: the record was deleted. */
    val deleted: Boolean

    /** ID of the user who created or last changed the record; the name is in [TreeFile.contributors]. */
    val contributor: String?

    /** IDs of records that were merged into this one (SPEC §9.4). */
    val mergedFrom: List<String>
}
