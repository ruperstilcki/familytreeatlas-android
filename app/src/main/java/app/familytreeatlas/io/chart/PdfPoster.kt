package app.familytreeatlas.io.chart

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import app.familytreeatlas.core.layout.TreeLayout
import java.io.OutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Paper for a tiled poster, in PDF points (1/72 inch), portrait. */
enum class Paper(val width: Int, val height: Int) {
    A4(595, 842),
    A3(842, 1191),
}

/** Texts printed on tiled posters, in the user's language. */
data class PosterTexts(
    val overview: String,
    /** (sheet code, row, rows, column, columns) -> footer text */
    val sheet: (String, Int, Int, Int, Int) -> String,
    val glue: String,
)

/**
 * PDF poster (SPEC §8.3), vector so it stays sharp at any size. One layout unit is one point, so
 * names print at 13 pt. Text and lines are embedded by Android's PDF writer with the system font.
 */
object PdfPoster {
    /** Most PDF readers do not open pages larger than 14 400 pt (200 in, about 5 m). */
    const val MAX_PAGE = 14_400.0

    private const val MARGIN = 36.0
    private const val TITLE = 56.0

    data class Result(val pages: Int, val scale: Double)

    /** One large page for a print shop; scaled down only if larger than [MAX_PAGE]. */
    fun singlePage(out: OutputStream, layout: TreeLayout, painter: ChartPainter, title: String?, subtitle: String?): Result {
        val top = MARGIN + if (title != null) TITLE else 0.0
        val contentW = max(layout.width + 2 * MARGIN, 320.0)
        val contentH = layout.height + top + MARGIN
        val scale = min(1.0, min(MAX_PAGE / contentW, MAX_PAGE / contentH))
        val doc = PdfDocument()
        try {
            // Rounding must not push a scaled page past the limit (14 400.0000001 -> 14 401).
            val w = min(MAX_PAGE.toInt(), ceil(contentW * scale - 1e-6).toInt())
            val h = min(MAX_PAGE.toInt(), ceil(contentH * scale - 1e-6).toInt())
            val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
            val c = page.canvas
            c.scale(scale.toFloat(), scale.toFloat())
            if (title != null) painter.drawTitle(c, MARGIN.toFloat(), MARGIN.toFloat(), title, subtitle)
            c.translate(MARGIN.toFloat(), top.toFloat())
            painter.draw(c)
            doc.finishPage(page)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
        return Result(1, scale)
    }

    /**
     * The chart at full size on A4 or A3 sheets that overlap by 1 cm, to tape together. The first
     * page is an overview showing which sheet goes where; each sheet names its place (B3 = row B,
     * column 3) and marks the overlap with a dashed line.
     */
    fun tiled(out: OutputStream, layout: TreeLayout, painter: ChartPainter, paper: Paper, title: String?, subtitle: String?, texts: PosterTexts): Result {
        val landscape = layout.width > layout.height
        val pageW = if (landscape) paper.height else paper.width
        val pageH = if (landscape) paper.width else paper.height
        val margin = 28f // 1 cm
        val footer = 16f
        val overlap = 28f
        val printW = pageW - 2 * margin
        val printH = pageH - 2 * margin - footer
        val chartW = layout.width.toFloat() + 2 * 8
        val chartH = layout.height.toFloat() + 2 * 8
        val stepX = printW - overlap
        val stepY = printH - overlap
        val cols = max(1, ceil((chartW - overlap) / stepX).toInt())
        val rows = max(1, ceil((chartH - overlap) / stepY).toInt())
        // Sheets with nothing on them (gaps in a wide tree) are not printed.
        val used = (0 until rows).flatMap { r -> (0 until cols).map { c -> r to c } }.filter { (r, c) ->
            hasContent(layout, RectF(c * stepX - 8f, r * stepY - 8f, c * stepX - 8f + printW, r * stepY - 8f + printH))
        }

        val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; strokeWidth = 0.8f; style = Paint.Style.STROKE; pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f) }
        val crop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 0.5f }
        val small = Paint(painter.subtitlePaint).apply { textSize = 9f }
        val label = Paint(painter.titlePaint).apply { textSize = 18f }

        val doc = PdfDocument()
        try {
            var pageNo = 1
            // Overview: the whole chart scaled down, with the sheet grid over it.
            run {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo++).create())
                val c = page.canvas
                var y = margin
                if (title != null) { painter.drawTitle(c, margin, y, title, subtitle); y += 60f }
                c.drawText(texts.overview, margin, y + 12f, small)
                y += 24f
                // Like a map: column numbers above, row letters on the left, sized to the cells.
                val header = 16f
                val s = min((printW - header) / (cols * stepX + overlap), (pageH - margin - footer - y - header) / (rows * stepY + overlap))
                val left = margin + header
                val top = y + header
                val colText = Paint(small).apply { textSize = (stepX * s * 0.5f).coerceIn(3f, 12f); textAlign = Paint.Align.CENTER }
                val rowText = Paint(small).apply { textSize = (stepY * s * 0.5f).coerceIn(3f, 12f); textAlign = Paint.Align.CENTER }
                for (col in 0 until cols) c.drawText("${col + 1}", left + (col * stepX + printW / 2) * s, top - 4f, colText)
                for (r in 0 until rows) c.drawText(code(r, 0).dropLast(1), margin + header / 2, top + (r * stepY + printH / 2) * s + rowText.textSize / 3, rowText)
                c.save()
                c.translate(left, top)
                c.scale(s, s)
                c.save(); c.translate(8f, 8f); painter.draw(c); c.restore()
                for ((r, col) in used) {
                    val x0 = col * stepX
                    val y0 = r * stepY
                    c.drawRect(x0, y0, x0 + printW, y0 + printH, dash.apply { strokeWidth = 0.6f / s })
                }
                c.restore()
                doc.finishPage(page)
            }
            for ((r, col) in used) {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo++).create())
                val c = page.canvas
                val x0 = col * stepX
                val y0 = r * stepY
                c.save()
                c.clipRect(margin, margin, margin + printW, margin + printH)
                c.translate(margin - x0 + 8f, margin - y0 + 8f)
                painter.draw(c, RectF(x0 - 8f, y0 - 8f, x0 - 8f + printW, y0 - 8f + printH))
                c.restore()
                // Where the next sheet starts: tape it over this line.
                if (col < cols - 1) c.drawLine(margin + stepX, margin, margin + stepX, margin + printH, dash.apply { strokeWidth = 0.8f })
                if (r < rows - 1) c.drawLine(margin, margin + stepY, margin + printW, margin + stepY, dash)
                cropMarks(c, margin, margin, margin + printW, margin + printH, crop)
                c.drawText(code(r, col), margin + 4f, margin - 8f, Paint(label).apply { textSize = 12f })
                c.drawText(texts.sheet(code(r, col), r + 1, rows, col + 1, cols) + " · " + texts.glue, margin, pageH - margin + 4f, small)
                doc.finishPage(page)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
        return Result(1 + used.size, 1.0)
    }

    /** Whether any box or line of the chart falls inside [r] (layout units). */
    private fun hasContent(layout: TreeLayout, r: RectF): Boolean {
        val w = layout.style.boxWidth.toFloat()
        val h = layout.style.boxHeight.toFloat()
        if (layout.boxes.any { b -> b.x < r.right && b.x + w > r.left && b.y < r.bottom && b.y + h > r.top }) return true
        return layout.lines.any { l ->
            min(l.from.x, l.to.x) <= r.right && max(l.from.x, l.to.x) >= r.left && min(l.from.y, l.to.y) <= r.bottom && max(l.from.y, l.to.y) >= r.top
        }
    }

    /** A1, A2 … B1 …: row letter (AA after Z), column number. */
    fun code(row: Int, col: Int): String {
        var r = row
        var letters = ""
        do { letters = ('A' + r % 26) + letters; r = r / 26 - 1 } while (r >= 0)
        return "$letters${col + 1}"
    }

    private fun cropMarks(c: Canvas, l: Float, t: Float, r: Float, b: Float, p: Paint) {
        val m = 10f
        for ((x, y) in listOf(l to t, r to t, l to b, r to b)) {
            c.drawLine(x - m, y, x - 3, y, p); c.drawLine(x + 3, y, x + m, y, p)
            c.drawLine(x, y - m, x, y - 3, p); c.drawLine(x, y + 3, x, y + m, p)
        }
    }
}
