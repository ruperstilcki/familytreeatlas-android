package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class EventType(
    /** Who can own the event: a person, a family, or either ([CUSTOM]). */
    val owner: EventOwner,
) {
    BIRTH(EventOwner.PERSON),

    /** Krštenje. */
    BAPTISM(EventOwner.PERSON),
    DEATH(EventOwner.PERSON),

    /** Sahrana. */
    BURIAL(EventOwner.PERSON),

    /** Venčanje. */
    MARRIAGE(EventOwner.FAMILY),
    DIVORCE(EventOwner.FAMILY),

    /** Zanimanje; the occupation itself is in [Event.description]. */
    OCCUPATION(EventOwner.PERSON),

    /** Prebivalište. */
    RESIDENCE(EventOwner.PERSON),

    /** User-defined type, named in [Event.customType]. */
    CUSTOM(EventOwner.ANY),
}

enum class EventOwner { PERSON, FAMILY, ANY }

@Serializable
data class Event(
    override val id: String,
    override val createdAt: String,
    override val updatedAt: String,
    override val deleted: Boolean = false,
    override val contributor: String? = null,
    override val mergedFrom: List<String> = emptyList(),
    /** The [Person] or [Family] the event belongs to, see [EventType.owner]. */
    val ownerId: String,
    val type: EventType,
    /** Name of the type when [type] is [EventType.CUSTOM]. */
    val customType: String? = null,
    val date: GenDate? = null,
    val placeId: String? = null,
    val description: String? = null,
    /**
     * A second version of the same fact, kept when two trees disagree (SPEC §9.3), e.g. birth in
     * 1890 according to one user and 1891 according to another. [contributor] says whose it is.
     */
    val isAlternative: Boolean = false,
    /** Kept from an imported GEDCOM file. */
    val gedcom: GedcomData? = null,
) : Record
