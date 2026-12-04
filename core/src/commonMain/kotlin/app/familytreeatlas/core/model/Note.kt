package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

/**
 * Free text attached to any record. A note with a [date] is something that happened then, e.g.
 * "1937: built the house" (SPEC §5.1); the person's notes read as a dated list.
 */
@Serializable
data class Note(
    override val id: String,
    override val createdAt: String,
    override val updatedAt: String,
    override val deleted: Boolean = false,
    override val contributor: String? = null,
    override val mergedFrom: List<String> = emptyList(),
    /** ID of the record the note is about. */
    val ownerId: String,
    val text: String,
    /** When it happened, if known. Optional: a note without a date is a plain note. */
    val date: GenDate? = null,
    /** Kept from an imported GEDCOM file. */
    val gedcom: GedcomData? = null,
) : Record
