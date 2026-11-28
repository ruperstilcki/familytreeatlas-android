package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

/** Free text attached to any record. */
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
    /** Kept from an imported GEDCOM file. */
    val gedcom: GedcomData? = null,
) : Record
