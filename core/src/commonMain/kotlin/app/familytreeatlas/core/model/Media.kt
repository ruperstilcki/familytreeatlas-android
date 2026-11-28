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
    /** Kept from an imported GEDCOM file. */
    val gedcom: GedcomData? = null,
) : Record

/** File extension for a media type, as used in stored file names. */
fun mediaFileExtension(mimeType: String): String = when (mimeType.lowercase()) {
    "image/png" -> "png"
    "image/webp" -> "webp"
    "image/gif" -> "gif"
    "image/heic", "image/heif" -> "heic"
    "image/tiff" -> "tif"
    "application/pdf" -> "pdf"
    else -> "jpg"
}

/** Media type for a file name or extension; `image/jpeg` when unknown. */
fun mediaTypeOf(fileName: String): String = when (fileName.substringAfterLast('.').lowercase()) {
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "heic", "heif" -> "image/heic"
    "tif", "tiff" -> "image/tiff"
    "pdf" -> "application/pdf"
    else -> "image/jpeg"
}

/** Where the file lives in `.fta.zip`, on Drive and in GEDCOM exports: `media/<sha256>.<ext>`. */
val Media.mediaPath: String get() = "media/$sha256.${mediaFileExtension(mimeType)}"
