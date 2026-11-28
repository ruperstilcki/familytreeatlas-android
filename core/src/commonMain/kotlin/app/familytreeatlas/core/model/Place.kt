package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

/**
 * A place (SPEC §5.2). The hierarchy is kept as separate levels (settlement, municipality,
 * district, country), which map to the parts of a GEDCOM `PLAC`.
 */
@Serializable
data class Place(
    override val id: String,
    override val createdAt: String,
    override val updatedAt: String,
    override val deleted: Boolean = false,
    override val contributor: String? = null,
    override val mergedFrom: List<String> = emptyList(),
    /** Settlement: village or town (mesto). */
    val name: String,
    /** Opština. */
    val municipality: String? = null,
    /** Okrug. */
    val district: String? = null,
    val country: String? = null,
    /** Latitude, -90..90. Set together with [lng]. */
    val lat: Double? = null,
    /** Longitude, -180..180. Set together with [lat]. */
    val lng: Double? = null,
    /** Earlier names of the place (e.g. under another state). */
    val historicalNames: List<String> = emptyList(),
    /** Kept from an imported GEDCOM file. */
    val gedcom: GedcomData? = null,
) : Record
