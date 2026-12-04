package app.familytreeatlas.ui.tree

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import app.familytreeatlas.core.layout.TreeLayout
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.ui.common.Labels
import app.familytreeatlas.ui.common.sexColor

/**
 * Draws a [TreeLayout] (layout units = dp) with pinch-zoom, pan, tap and long press. [centerKey]
 * changes when the view should jump back to [rootId], e.g. after choosing another person; without
 * a [rootId] the whole chart is fitted to the screen. [highlightIds] get an outline.
 */
@Composable
fun TreeCanvas(
    layout: TreeLayout,
    index: TreeIndex,
    rootId: String?,
    labels: Labels,
    centerKey: Any,
    onTap: (String) -> Unit,
    modifier: Modifier = Modifier,
    highlightIds: Set<String> = setOfNotNull(rootId),
    onLongPress: (String) -> Unit = {},
) {
    val density = LocalDensity.current.density
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val currentLayout by rememberUpdatedState(layout)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLongPress by rememberUpdatedState(onLongPress)

    // Centre the root when it changes (or on request), keeping the user's zoom. Without a root,
    // fit the whole chart (zooming out, never in).
    LaunchedEffect(centerKey, viewport, layout.boxes.isEmpty()) {
        if (viewport == IntSize.Zero || layout.boxes.isEmpty()) return@LaunchedEffect
        if (rootId == null) {
            val margin = 16f * density
            val w = layout.width.toFloat() * density
            val h = layout.height.toFloat() * density
            scale = minOf((viewport.width - 2 * margin) / w, (viewport.height - 2 * margin) / h, 1f).coerceIn(MIN_SCALE, MAX_SCALE)
            offset = Offset((viewport.width - w * scale) / 2f, (viewport.height - h * scale) / 2f)
            return@LaunchedEffect
        }
        val root = layout.boxOf(rootId) ?: return@LaunchedEffect
        val cx = (root.x + layout.style.boxWidth / 2).toFloat() * density * scale
        val cy = (root.y + layout.style.boxHeight / 2).toFloat() * density * scale
        offset = Offset(viewport.width / 2f - cx, viewport.height / 2f - cy)
    }

    // Text is measured once per layout, at layout scale; the canvas transform zooms it.
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val nameStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)
    val surnameStyle = nameStyle.copy(fontWeight = FontWeight.SemiBold)
    val yearsStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
    val textColor = MaterialTheme.colorScheme.onSurface
    val texts: Map<String, List<TextLayoutResult>> = remember(layout, index, labels, textColor) {
        val width = ((layout.style.boxWidth - 16) * density).toInt().coerceAtLeast(1)
        fun measure(text: String, style: TextStyle) =
            measurer.measure(text, style.copy(color = textColor), overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = width))
        layout.boxes.map { it.personId }.distinct().associateWith { id ->
            val p = index.person(id)
            val given = p?.givenNames?.takeIf { it.isNotBlank() } ?: if (p?.surname.isNullOrBlank()) labels.name(p) else ""
            listOf(
                measure(given, nameStyle),
                measure(p?.surname.orEmpty(), surnameStyle),
                measure(labels.lifeSpan(index, id), yearsStyle),
            )
        }
    }
    val colors = mapOf(Sex.M to sexColor(Sex.M), Sex.F to sexColor(Sex.F), Sex.U to sexColor(Sex.U))
    val lineColor = MaterialTheme.colorScheme.outline
    val rootColor = MaterialTheme.colorScheme.primary
    val markColor = MaterialTheme.colorScheme.onSurfaceVariant

    Canvas(
        modifier
            .onSizeChanged { viewport = it }
            .semantics { contentDescription = "tree" }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                    offset = (offset - centroid) * (newScale / scale) + centroid + pan
                    scale = newScale
                }
            }
            .pointerInput(Unit) {
                fun boxAt(p: Offset) = currentLayout.boxAt(
                    ((p.x - offset.x) / (scale * density)).toDouble(),
                    ((p.y - offset.y) / (scale * density)).toDouble(),
                )
                detectTapGestures(
                    onTap = { p -> boxAt(p)?.let { currentOnTap(it.personId) } },
                    onLongPress = { p -> boxAt(p)?.let { currentOnLongPress(it.personId) } },
                    onDoubleTap = { p ->
                        val newScale = (scale * 1.6f).coerceAtMost(MAX_SCALE)
                        offset = (offset - p) * (newScale / scale) + p
                        scale = newScale
                    },
                )
            },
    ) {
        val unit = density * scale
        val w = layout.style.boxWidth.toFloat()
        val h = layout.style.boxHeight.toFloat()
        // Only draw what is on screen.
        val left = -offset.x / unit
        val top = -offset.y / unit
        val right = left + size.width / unit
        val bottom = top + size.height / unit

        withTransform({
            translate(offset.x, offset.y)
            scale(unit, unit, pivot = Offset.Zero)
        }) {
            for (line in layout.lines) {
                drawLine(
                    lineColor,
                    Offset(line.from.x.toFloat(), line.from.y.toFloat()),
                    Offset(line.to.x.toFloat(), line.to.y.toFloat()),
                    strokeWidth = 1.5f,
                )
            }
            for (box in layout.boxes) {
                val bx = box.x.toFloat()
                val by = box.y.toFloat()
                if (bx > right || bx + w < left || by > bottom || by + h < top) continue
                val sex = index.person(box.personId)?.sex ?: Sex.U
                val fill = colors[sex] ?: colors.getValue(Sex.U)
                drawRoundRect(
                    color = if (box.repeated || box.context) fill.copy(alpha = 0.55f) else fill,
                    topLeft = Offset(bx, by), size = Size(w, h), cornerRadius = CornerRadius(10f),
                )
                if (box.personId in highlightIds && (box.isRoot || !box.repeated)) {
                    drawRoundRect(rootColor, Offset(bx, by), Size(w, h), CornerRadius(10f), style = Stroke(width = 3f))
                }
                if (box.moreAbove) drawMark(markColor, bx + w / 2, by + 2f, up = true)
                if (box.moreBelow) drawMark(markColor, bx + w / 2, by + h - 2f, up = false)
                // Text is laid out in pixels at scale 1; draw it scaled back to layout units.
                texts[box.personId]?.let { lines ->
                    withTransform({ scale(1 / density, 1 / density, pivot = Offset(bx + 8f, by + 8f)) }) {
                        var ty = by + 8f
                        lines.forEach { t ->
                            drawText(t, topLeft = Offset(bx + 8f, ty))
                            ty += t.size.height.toFloat()
                        }
                    }
                }
            }
        }
    }
}

private const val MIN_SCALE = 0.15f
private const val MAX_SCALE = 4f

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMark(color: Color, cx: Float, y: Float, up: Boolean) {
    val d = if (up) 1f else -1f
    val path = Path().apply {
        moveTo(cx - 6f, y + 6f * d)
        lineTo(cx, y)
        lineTo(cx + 6f, y + 6f * d)
    }
    drawPath(path, color, style = Stroke(width = 2f))
}
