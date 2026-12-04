package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class Sex {
    /** Male. */
    M,

    /** Female. */
    F,

    /** Other / non-binary (GEDCOM 7 `X`). */
    X,

    /** Unknown. */
    U,
}

@Serializable
data class Person(
    override val id: String,
    override val createdAt: String,
    override val updatedAt: String,
    override val deleted: Boolean = false,
    override val contributor: String? = null,
    override val mergedFrom: List<String> = emptyList(),
    val givenNames: String? = null,
    val surname: String? = null,
    /** Surname at birth (maiden name). */
    val birthSurname: String? = null,
    val nickname: String? = null,
    val sex: Sex = Sex.U,
    /** Set by the user. `null` means decided automatically, see [isLiving]. */
    val living: Boolean? = null,
    /**
     * The user turned the grave location off for this person: the burial place (the grave) stays
     * stored but is not shown (SPEC §5.2).
     */
    val graveHidden: Boolean = false,
    /** [Media] record shown as the person's photo. */
    val primaryPhotoId: String? = null,
    /** Kept from an imported GEDCOM file. */
    val gedcom: GedcomData? = null,
) : Record
