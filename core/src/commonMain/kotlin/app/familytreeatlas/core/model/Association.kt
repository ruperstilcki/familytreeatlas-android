package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AssociationRole {
    /** Kršteni kum: the godparent of a person, at baptism. */
    GODPARENT,

    /** Venčani kum: the witness at a couple's wedding. */
    WEDDING_WITNESS,
}

/**
 * A tie between people who are not related by family, as GEDCOM `ASSO` (SPEC §5.2): the
 * [associateId] person is the kum of the [ownerId] record.
 */
@Serializable
data class Association(
    override val id: String,
    override val createdAt: String,
    override val updatedAt: String,
    override val deleted: Boolean = false,
    override val contributor: String? = null,
    override val mergedFrom: List<String> = emptyList(),
    /** The godchild ([Person]) for [AssociationRole.GODPARENT], the couple ([Family]) for [AssociationRole.WEDDING_WITNESS]. */
    val ownerId: String,
    /** The kum ([Person]). */
    val associateId: String,
    val role: AssociationRole,
    /** Kept from an imported GEDCOM file; `value` is the original `RELA` text (e.g. "Kuma"). */
    val gedcom: GedcomData? = null,
) : Record
