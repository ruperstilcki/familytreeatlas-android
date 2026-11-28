package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

/**
 * What a record kept from the GEDCOM file it was imported from, so an export gives it back
 * (SPEC §8.1: unknown tags are kept).
 */
@Serializable
data class GedcomData(
    /** The record's `@xref@` in the file, reused on export so kept pointers stay valid. */
    val xref: String? = null,
    /** The original tag where the model maps several to one (e.g. `CHR` and `BAPM` to baptism). */
    val tag: String? = null,
    /** The original value where the model keeps a cleaned-up form (e.g. the `PLAC` text). */
    val value: String? = null,
    /** Substructures the model does not know, in file order. */
    val extras: List<GedcomExtra> = emptyList(),
)

/**
 * A kept GEDCOM substructure: [lines] are GEDCOM text whose top line has level 0, written back
 * under the structure named by [under] (dot-separated tags from the record, e.g. `NAME`, `PLAC`;
 * empty for the record itself).
 */
@Serializable
data class GedcomExtra(val under: String = "", val lines: String)
