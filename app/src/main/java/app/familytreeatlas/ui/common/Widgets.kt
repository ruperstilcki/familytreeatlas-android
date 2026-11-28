package app.familytreeatlas.ui.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import app.familytreeatlas.R
import app.familytreeatlas.core.date.parseDateInput
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.text.normalizeName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Date input that shows how the text was understood (SPEC §5.2: the text itself is always kept). */
@Composable
fun DateField(
    label: String,
    text: String,
    onText: (String) -> Unit,
    julian: Boolean,
    onJulian: (Boolean) -> Unit,
    labels: Labels,
    modifier: Modifier = Modifier,
) {
    val parsed = remember(text, julian) { parseDateInput(text, if (julian) DateCalendar.JULIAN else DateCalendar.GREGORIAN) }
    Column(modifier) {
        OutlinedTextField(
            value = text,
            onValueChange = onText,
            label = { Text(label) },
            placeholder = { Text(stringResource(R.string.date_hint)) },
            singleLine = true,
            supportingText = {
                when {
                    parsed == null -> Unit
                    parsed.year == null && parsed.endYear == null -> Text(stringResource(R.string.date_not_understood))
                    parsed.problems().isNotEmpty() -> Text(stringResource(R.string.date_invalid), color = MaterialTheme.colorScheme.error)
                    else -> Text(stringResource(R.string.date_understood, labels.date(parsed)))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = julian, onCheckedChange = onJulian)
            Text(stringResource(R.string.date_julian), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Place input with suggestions from places already in the tree. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceField(text: String, onText: (String) -> Unit, places: Collection<Place>, labels: Labels, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val suggestions = remember(text, places) {
        val q = normalizeName(text)
        if (q.isEmpty()) emptyList() else places.filter { normalizeName(it.name).startsWith(q) && it.name != text.trim() }.take(6)
    }
    val show = expanded && suggestions.isNotEmpty()
    ExposedDropdownMenuBox(expanded = show, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = text,
            onValueChange = { onText(it); expanded = true },
            label = { Text(stringResource(R.string.place)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = show, onDismissRequest = { expanded = false }) {
            suggestions.forEach { p ->
                DropdownMenuItem(text = { Text(labels.place(p)) }, onClick = { onText(p.name); expanded = false })
            }
        }
    }
}

@Composable
fun ConfirmDialog(text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Box colours by sex, readable in light and dark theme. */
@Composable
fun sexColor(sex: Sex): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (sex) {
        Sex.M -> if (dark) Color(0xFF263A55) else Color(0xFFDDE8F8)
        Sex.F -> if (dark) Color(0xFF52283A) else Color(0xFFF9DDE7)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

private object ThumbnailCache : LruCache<String, ImageBitmap>(24 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
}

/** A photo scaled down for display, upright per its EXIF orientation. */
@Composable
fun PhotoThumbnail(file: File, size: Dp, contentDescription: String?, modifier: Modifier = Modifier) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val key = "${file.path}@$px"
    var image by remember(key) { mutableStateOf(ThumbnailCache.get(key)) }
    LaunchedEffect(key) {
        if (image == null) image = withContext(Dispatchers.IO) { loadThumbnail(file, px) }?.also { ThumbnailCache.put(key, it) }
    }
    Box(
        modifier.size(size).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        image?.let { Image(it, contentDescription, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

private fun loadThumbnail(file: File, targetPx: Int): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) sample *= 2
    val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val rotation = runCatching { ExifInterface(file).rotationDegrees }.getOrDefault(0)
    val upright = if (rotation == 0) bitmap else
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    upright.asImageBitmap()
}.getOrNull()

/** Section title in profile-like screens. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}
