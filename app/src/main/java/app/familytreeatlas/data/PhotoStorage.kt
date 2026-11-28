package app.familytreeatlas.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import app.familytreeatlas.core.model.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Photo files, stored by content as `files/media/<sha256>.<ext>` (SPEC §7, §8.2): the same
 * photo added twice is stored once, and the name matches the layout on Drive and in `.fta.zip`.
 */
class PhotoStorage(private val context: Context) {
    private val dir = File(context.filesDir, "media")

    data class Stored(val sha256: String, val mimeType: String, val fileName: String, val width: Int?, val height: Int?)

    fun file(media: Media): File = file(media.sha256, media.mimeType)

    fun file(sha256: String, mimeType: String): File = File(dir, "$sha256.${extension(mimeType)}")

    /** Copies a picked or captured image into storage. */
    suspend fun import(uri: Uri): Stored = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
        val name = displayName(uri) ?: "photo.${extension(mimeType)}"
        dir.mkdirs()
        val tmp = File.createTempFile("import", ".tmp", context.cacheDir)
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            resolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Cannot open $uri" }
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            val target = file(sha, mimeType)
            if (!target.exists() && !tmp.renameTo(target)) tmp.copyTo(target)
            val (w, h) = dimensions(target)
            Stored(sha, mimeType, name, w, h)
        } finally {
            tmp.delete()
        }
    }

    /**
     * Stores a file from a stream (zip entry). Returns null if [expectedSha] is given and the
     * content does not match it.
     */
    fun store(input: java.io.InputStream, fileName: String, mimeType: String, expectedSha: String? = null): Stored? {
        dir.mkdirs()
        val tmp = File.createTempFile("store", ".tmp", context.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            tmp.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (expectedSha != null && sha != expectedSha) return null
            val target = file(sha, mimeType)
            if (!target.exists() && !tmp.renameTo(target)) tmp.copyTo(target)
            val (w, h) = dimensions(target)
            return Stored(sha, mimeType, fileName, w, h)
        } finally {
            tmp.delete()
        }
    }

    /** A photo already stored on this device, found by its content hash. */
    fun existing(sha256: String, mimeType: String): Stored? {
        val f = file(sha256, mimeType).takeIf { it.exists() } ?: return null
        val (w, h) = dimensions(f)
        return Stored(sha256, mimeType, f.name, w, h)
    }

    /** A fresh file for the camera app to write into, and its shareable URI. */
    fun cameraTarget(): Pair<File, Uri> {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "capture.jpg").apply { delete() }
        return file to FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    /** Pixel size as shown, so a photo rotated by EXIF reports its upright size. */
    private fun dimensions(file: File): Pair<Int?, Int?> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        val w = opts.outWidth.takeIf { it > 0 }
        val h = opts.outHeight.takeIf { it > 0 }
        val rotation = runCatching { ExifInterface(file).rotationDegrees }.getOrDefault(0)
        return if (rotation == 90 || rotation == 270) h to w else w to h
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        fun extension(mimeType: String): String = app.familytreeatlas.core.model.mediaFileExtension(mimeType)
    }
}
