package app.familytreeatlas.core.io

import app.familytreeatlas.core.FORMAT_VERSION
import app.familytreeatlas.core.canReadFormat
import app.familytreeatlas.core.model.TreeFormatException
import app.familytreeatlas.core.model.UnsupportedFormatVersionException
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** `manifest.json` of a `.fta.zip` (SPEC §8.2). */
@Serializable
data class FtaManifest @OptIn(ExperimentalSerializationApi::class) constructor(
    @EncodeDefault val formatVersion: Int = FORMAT_VERSION,
    val appVersion: String,
    val exportedAt: String,
    val treeId: String,
    /** ID of the user who exported it. */
    val contributor: String? = null,
)

/**
 * The `.fta.zip` package: a full, lossless backup in the same format as sync (SPEC §8.2):
 * ```
 * manifest.json    formatVersion, appVersion, exportedAt, treeId, contributor
 * tree.json        all records (SPEC §5.3)
 * media/           photos named by sha256
 * ```
 */
object FtaPackage {
    const val MANIFEST = "manifest.json"
    const val TREE = "tree.json"
    const val MEDIA_DIR = "media/"
    const val EXTENSION = ".fta.zip"

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun manifest(m: FtaManifest): String = json.encodeToString(FtaManifest.serializer(), m)

    /** @throws TreeFormatException if it is not a manifest this app can read. */
    fun readManifest(text: String): FtaManifest {
        val m = try {
            json.decodeFromString(FtaManifest.serializer(), text)
        } catch (e: SerializationException) {
            throw TreeFormatException("Invalid $MANIFEST: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw TreeFormatException("Invalid $MANIFEST: ${e.message}", e)
        }
        if (!canReadFormat(m.formatVersion)) throw UnsupportedFormatVersionException(m.formatVersion)
        return m
    }

    /** `media/<sha256>.<ext>`: the SHA-256 in a media entry name, or null if it is not one. */
    fun shaOf(entryName: String): String? =
        Regex("^media/([0-9a-f]{64})\\.[A-Za-z0-9]+$").matchEntire(entryName)?.groupValues?.get(1)
}
