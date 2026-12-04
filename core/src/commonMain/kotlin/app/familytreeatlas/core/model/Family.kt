package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class FamilyType {
    /** Brak. */
    MARRIED,

    /** Vanbračna zajednica. */
    PARTNERS,

    /** Veridba. */
    ENGAGED,
    UNKNOWN,
}

/**
 * A couple and their children, as in GEDCOM `FAM`. Both partners are optional, so a family can
 * have a single parent, or only children whose parents are unknown.
 */
@Serializable
data class Family(
    override val id: String,
    override val createdAt: String,
    override val updatedAt: String,
    override val deleted: Boolean = false,
    override val contributor: String? = null,
    override val mergedFrom: List<String> = emptyList(),
    val partner1Id: String? = null,
    val partner2Id: String? = null,
    val type: FamilyType = FamilyType.UNKNOWN,
    /** Kept from an imported GEDCOM file. */
    val gedcom: GedcomData? = null,
) : Record

@Serializable
enum class Pedigree {
    /** Biološko. */
    BIRTH,

    /** Usvojeno. */
    ADOPTED,

    /** Pastorče. */
    STEP,

    /** Hranjenik. */
    FOSTER,
    UNKNOWN,
}

/** A child in a [Family]. A person can be a child in several families (e.g. birth and adoptive). */
@Serializable
data class FamilyChild(
    override val id: String,
    override val createdAt: String,
    override val updatedAt: String,
    override val deleted: Boolean = false,
    override val contributor: String? = null,
    override val mergedFrom: List<String> = emptyList(),
    val familyId: String,
    val childId: String,
    /** GEDCOM treats a missing `PEDI` as birth, so that is the default. */
    val pedigree: Pedigree = Pedigree.BIRTH,
    /** Kept from an imported GEDCOM file. */
    val gedcom: GedcomData? = null,
) : Record

/** Which parent two half-siblings share. */
enum class ParentSide {
    /** Po ocu. */
    FATHER,

    /** Po majci. */
    MOTHER,
}
