package app.familytreeatlas.core.model

import kotlinx.serialization.Serializable

/**
 * A photo or other file. The file itself is stored by content as `media/<sha256>.<ext>`
 * (SPEC §7, §8.2), so the same photo is stored only once.
 */
@Serializable
data class Media(
    override val id: String,
    override val createdAt: String,
    override val updatedAt: String,
    override val deleted: Boolean = false,
    override val contributor: String? = null,
    override val mergedFrom: List<String> = emptyList(),
    /** Original file name, for display and export. */
    val fileName: String,
    val mimeType: String,
    /** SHA-256 of the file content, 64 lowercase hex digits. */
    val sha256: String,
    val width: Int? = null,
    val height: Int? = null,
    val caption: String? = null,
    /** Persons who appear in the photo. */
    val personIds: List<String> = emptyList(),
) : Record
