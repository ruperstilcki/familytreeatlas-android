package app.familytreeatlas.core.chart

import app.familytreeatlas.core.layout.LayoutBox
import app.familytreeatlas.core.layout.TreeLayout
import app.familytreeatlas.core.model.Sex
import kotlin.math.max

/** The text of one person's box: given names, surname (bold) and years. */
data class BoxText(val given: String, val surname: String, val years: String, val sex: Sex)

/** Chart colours as CSS colours, shared by SVG and the Android renderer. */
data class ChartColors(
    val male: String = "#DDE8F8",
    val female: String = "#F9DDE7",
    val other: String = "#ECECEF",
    val line: String = "#73777F",
    val text: String = "#1A1C1E",
    val focus: String = "#3B6939",
    val background: String = "#FFFFFF",
) {
    fun fill(sex: Sex) = when (sex) { Sex.M -> male; Sex.F -> female; else -> other }
}

/** Font sizes and text positions in layout units, shared by SVG and the Android renderer. */
object ChartText {
    /** Box size for three short lines of text, used on screen and in every export. */
    val STYLE = app.familytreeatlas.core.layout.LayoutStyle(boxWidth = 168.0, boxHeight = 72.0)

    const val PADDING = 8.0
    const val NAME_SIZE = 13.0
    const val YEARS_SIZE = 11.0

    /** Baselines of the three text lines from the top of the box. */
    val BASELINES = listOf(22.0, 40.0, 58.0)

    /** Rough width of an average character of a sans-serif font, in font sizes. */
    private const val AVERAGE_CHAR = 0.56

    /** Shortens [text] with an ellipsis to fit [width] (estimated, as SVG has no text measuring). */
    fun fit(text: String, width: Double, fontSize: Double): String {
        val max = (width / (fontSize * AVERAGE_CHAR)).toInt().coerceAtLeast(1)
        return if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"
    }
}

/**
 * SVG of a chart (SPEC §8.3): plain text, unlimited zoom in any browser, made from the same layout
 * as the screen. One layout unit is one SVG pixel.
 */
object SvgExport {
    private const val MARGIN = 24.0
    private const val TITLE_HEIGHT = 56.0

    fun render(
        layout: TreeLayout,
        text: (personId: String) -> BoxText,
        title: String? = null,
        subtitle: String? = null,
        focusId: String? = null,
        colors: ChartColors = ChartColors(),
    ): String {
        val top = MARGIN + if (title != null) TITLE_HEIGHT else 0.0
        val width = max(layout.width + 2 * MARGIN, 320.0)
        val height = layout.height + top + MARGIN
        val w = layout.style.boxWidth
        val h = layout.style.boxHeight
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="${n(width)}" height="${n(height)}" viewBox="0 0 ${n(width)} ${n(height)}" font-family="Roboto, 'Noto Sans', 'Segoe UI', Arial, sans-serif">""").append('\n')
        sb.append("""<rect width="100%" height="100%" fill="${colors.background}"/>""").append('\n')
        if (title != null) {
            sb.append("""<text x="${n(MARGIN)}" y="${n(MARGIN + 24)}" font-size="24" font-weight="bold" fill="${colors.text}">${esc(title)}</text>""").append('\n')
            subtitle?.let { sb.append("""<text x="${n(MARGIN)}" y="${n(MARGIN + 46)}" font-size="14" fill="${colors.line}">${esc(it)}</text>""").append('\n') }
        }
        sb.append("""<g transform="translate(${n(MARGIN)} ${n(top)})">""").append('\n')
        sb.append("""<g stroke="${colors.line}" stroke-width="1.5" fill="none">""").append('\n')
        for (l in layout.lines) {
            sb.append("""<line x1="${n(l.from.x)}" y1="${n(l.from.y)}" x2="${n(l.to.x)}" y2="${n(l.to.y)}"/>""").append('\n')
        }
        sb.append("</g>\n")
        for (b in layout.boxes) box(sb, b, text(b.personId), w, h, focusId, colors)
        sb.append("</g>\n</svg>\n")
        return sb.toString()
    }

    private fun box(sb: StringBuilder, b: LayoutBox, t: BoxText, w: Double, h: Double, focusId: String?, colors: ChartColors) {
        val focus = b.personId == focusId && (b.isRoot || !b.repeated)
        val stroke = if (focus) """ stroke="${colors.focus}" stroke-width="3"""" else ""
        val opacity = if (b.repeated) """ fill-opacity="0.55"""" else ""
        sb.append("""<g><title>${esc(listOf(t.given, t.surname).filter { it.isNotBlank() }.joinToString(" "))}</title>""")
        sb.append("""<rect x="${n(b.x)}" y="${n(b.y)}" width="${n(w)}" height="${n(h)}" rx="10" fill="${colors.fill(t.sex)}"$opacity$stroke/>""")
        val textWidth = w - 2 * ChartText.PADDING
        val x = n(b.x + ChartText.PADDING)
        val lines = listOf(
            Triple(t.given, ChartText.NAME_SIZE, ""),
            Triple(t.surname, ChartText.NAME_SIZE, """ font-weight="bold""""),
            Triple(t.years, ChartText.YEARS_SIZE, ""),
        )
        lines.forEachIndexed { i, (s, size, weight) ->
            if (s.isNotBlank()) {
                val y = n(b.y + ChartText.BASELINES[i])
                sb.append("""<text x="$x" y="$y" font-size="${n(size)}"$weight fill="${colors.text}">${esc(ChartText.fit(s, textWidth, size))}</text>""")
            }
        }
        if (b.moreAbove) sb.append(chevron(b.x + w / 2, b.y + 3, up = true, colors.line))
        if (b.moreBelow) sb.append(chevron(b.x + w / 2, b.y + h - 3, up = false, colors.line))
        sb.append("</g>\n")
    }

    private fun chevron(cx: Double, y: Double, up: Boolean, color: String): String {
        val d = if (up) 6.0 else -6.0
        return """<polyline points="${n(cx - 6)},${n(y + d)} ${n(cx)},${n(y)} ${n(cx + 6)},${n(y + d)}" fill="none" stroke="$color" stroke-width="2"/>"""
    }

    /** Numbers without needless decimals, the same on every platform. */
    private fun n(v: Double): String {
        val r = kotlin.math.round(v * 10) / 10
        return if (r == kotlin.math.floor(r)) r.toLong().toString() else r.toString()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
