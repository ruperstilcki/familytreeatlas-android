package app.familytreeatlas.io.chart

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import app.familytreeatlas.core.chart.BoxText
import app.familytreeatlas.core.chart.ChartColors
import app.familytreeatlas.core.chart.ChartText
import app.familytreeatlas.core.layout.TreeLayout
import app.familytreeatlas.core.model.Sex
import androidx.core.graphics.toColorInt

/**
 * Draws a [TreeLayout] on an Android canvas exactly like [app.familytreeatlas.core.chart.SvgExport]
 * (same colours, sizes and text lines), in layout units. Used for PDF pages and PNG strips; only
 * what falls inside the visible rectangle is drawn, so large charts stay cheap.
 */
class ChartPainter(
    private val layout: TreeLayout,
    private val text: (String) -> BoxText,
    private val focusId: String?,
    colors: ChartColors = ChartColors(),
) {
    private val w = layout.style.boxWidth.toFloat()
    private val h = layout.style.boxHeight.toFloat()
    private val fills = mapOf(
        Sex.M to fill(colors.male), Sex.F to fill(colors.female), Sex.X to fill(colors.other), Sex.U to fill(colors.other),
    )
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.line.toColorInt(); strokeWidth = 1.5f; style = Paint.Style.STROKE }
    private val focus = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.focus.toColorInt(); strokeWidth = 3f; style = Paint.Style.STROKE }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.line.toColorInt(); strokeWidth = 2f; style = Paint.Style.STROKE }
    private val name = textPaint(colors.text, ChartText.NAME_SIZE, bold = false)
    private val surname = textPaint(colors.text, ChartText.NAME_SIZE, bold = true)
    private val years = textPaint(colors.text, ChartText.YEARS_SIZE, bold = false)
    val titlePaint = textPaint(colors.text, 24.0, bold = true)
    val subtitlePaint = textPaint(colors.line, 14.0, bold = false)

    /** Text lines per person, shortened once to fit the box. */
    private val lines = HashMap<String, List<String>>()

    fun draw(canvas: Canvas, visible: RectF? = null) {
        val v = visible?.let { RectF(it).apply { inset(-4f, -4f) } }
        for (l in layout.lines) {
            val x1 = l.from.x.toFloat(); val y1 = l.from.y.toFloat(); val x2 = l.to.x.toFloat(); val y2 = l.to.y.toFloat()
            if (v != null && (maxOf(x1, x2) < v.left || minOf(x1, x2) > v.right || maxOf(y1, y2) < v.top || minOf(y1, y2) > v.bottom)) continue
            canvas.drawLine(x1, y1, x2, y2, line)
        }
        for (b in layout.boxes) {
            val x = b.x.toFloat()
            val y = b.y.toFloat()
            if (v != null && (x > v.right || x + w < v.left || y > v.bottom || y + h < v.top)) continue
            val t = text(b.personId)
            val paint = fills.getValue(t.sex)
            paint.alpha = if (b.repeated) 140 else 255
            canvas.drawRoundRect(x, y, x + w, y + h, 10f, 10f, paint)
            if (b.personId == focusId && (b.isRoot || !b.repeated)) canvas.drawRoundRect(x, y, x + w, y + h, 10f, 10f, focus)
            val texts = lines.getOrPut(b.personId) { fit(t) }
            val tx = x + ChartText.PADDING.toFloat()
            listOf(name, surname, years).forEachIndexed { i, p ->
                if (texts[i].isNotEmpty()) canvas.drawText(texts[i], tx, y + ChartText.BASELINES[i].toFloat(), p)
            }
            if (b.moreAbove) chevron(canvas, x + w / 2, y + 3f, up = true)
            if (b.moreBelow) chevron(canvas, x + w / 2, y + h - 3f, up = false)
        }
    }

    fun drawTitle(canvas: Canvas, x: Float, y: Float, title: String, subtitle: String?) {
        canvas.drawText(title, x, y + 24f, titlePaint)
        subtitle?.let { canvas.drawText(it, x, y + 46f, subtitlePaint) }
    }

    private fun fit(t: BoxText): List<String> {
        val width = w - 2 * ChartText.PADDING.toFloat()
        return listOf(t.given to name, t.surname to surname, t.years to years).map { (s, p) ->
            TextUtils.ellipsize(s, p, width, TextUtils.TruncateAt.END).toString()
        }
    }

    private fun chevron(canvas: Canvas, cx: Float, y: Float, up: Boolean) {
        val d = if (up) 6f else -6f
        canvas.drawPath(Path().apply { moveTo(cx - 6, y + d); lineTo(cx, y); lineTo(cx + 6, y + d) }, mark)
    }

    private fun fill(color: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toColorInt(); style = Paint.Style.FILL }

    private fun textPaint(color: String, size: Double, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toColorInt()
        textSize = size.toFloat()
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        isSubpixelText = true
        isLinearText = true // text scales smoothly when the chart is scaled
    }
}
