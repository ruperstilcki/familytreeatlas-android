package app.familytreeatlas.io.chart

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.familytreeatlas.R
import app.familytreeatlas.core.chart.ChartScope
import app.familytreeatlas.core.layout.TreeLayout
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.ui.common.Labels
import java.io.OutputStream

/**
 * "Family book" (SPEC §8.3): an A4 text report of everyone in the chosen scope, by generation,
 * with numbers so relatives refer to each other. Its length is not limited; it just gets more
 * pages.
 */
class FamilyBook(private val res: Resources, private val labels: Labels) {
    private val pageW = 595
    private val pageH = 842
    private val margin = 56f
    private val width = (pageW - 2 * margin).toInt()

    private val titlePaint = paint(26f, bold = true)
    private val headingPaint = paint(16f, bold = true)
    private val namePaint = paint(12f, bold = true)
    private val bodyPaint = paint(10f, bold = false)
    private val notePaint = paint(10f, bold = false).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC); color = Color.DKGRAY }
    private val footerPaint = paint(8f, bold = false).apply { color = Color.GRAY }
    private val calendarPaint = paint(8f, bold = false).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC); color = Color.GRAY }

    /** Persons in book order, grouped by generation (oldest first; for ancestors the person first). */
    fun order(index: TreeIndex, scope: ChartScope, layout: TreeLayout): List<List<String>> {
        val seen = LinkedHashSet<String>()
        val generation = HashMap<String, Int>()
        if (scope is ChartScope.WholeTree) {
            val depth = depths(index)
            index.file.persons.filter { it.id in index.persons }.forEach { generation[it.id] = depth.getValue(it.id); seen += it.id }
        } else {
            layout.boxes.forEach { if (seen.add(it.personId)) generation[it.personId] = it.generation }
        }
        val ancestors = scope is ChartScope.Ancestors || scope is ChartScope.BranchOf
        val keys = generation.values.distinct().let { if (ancestors) it.sortedDescending() else it.sorted() }
        return keys.map { g -> seen.filter { generation[it] == g } }
    }

    /** Generation from the oldest known ancestor; people who married in take their partner's. */
    private fun depths(index: TreeIndex): Map<String, Int> {
        val memo = HashMap<String, Int>()
        fun depth(id: String, path: Set<String>): Int = memo[id] ?: run {
            val (a, b) = index.parents(id)
            val parents = listOfNotNull(a, b).filter { it.id !in path }
            val d = if (parents.isEmpty()) 0 else parents.maxOf { depth(it.id, path + id) } + 1
            memo[id] = d
            d
        }
        index.persons.keys.forEach { depth(it, emptySet()) }
        val out = HashMap(memo)
        for (id in index.persons.keys) {
            val (a, b) = index.parents(id)
            if (a == null && b == null) {
                val partnerDepth = index.familiesAsPartner(id).mapNotNull { f -> index.spouse(f, id)?.id?.let { memo[it] } }.maxOrNull()
                if (partnerDepth != null) out[id] = partnerDepth
            }
        }
        return out
    }

    fun write(out: OutputStream, index: TreeIndex, scope: ChartScope, layout: TreeLayout, title: String, subtitle: String): Int {
        val groups = order(index, scope, layout)
        val number = HashMap<String, Int>()
        groups.flatten().forEachIndexed { i, id -> number[id] = i + 1 }
        fun ref(id: String) = labels.name(index.person(id)) + (number[id]?.let { " ($it)" } ?: "")

        val doc = PdfDocument()
        val writer = PageWriter(doc, title)
        try {
            // Title page
            writer.newPage()
            writer.paragraph(title, titlePaint, gapAfter = 12f)
            writer.paragraph(subtitle, bodyPaint, gapAfter = 4f)
            writer.paragraph(res.getQuantityString(R.plurals.person_count, number.size, number.size), bodyPaint, gapAfter = 4f)
            writer.paragraph(res.getString(R.string.book_made_with), footerPaint)

            groups.forEachIndexed { g, ids ->
                writer.newPage()
                writer.paragraph(res.getString(R.string.book_generation, g + 1), headingPaint, gapAfter = 10f)
                for (id in ids) {
                    val p = index.person(id) ?: continue
                    val head = buildString {
                        append(number[id]).append(". ").append(labels.name(p))
                        p.nickname?.let { append(" „").append(it).append("“") }
                        p.birthSurname?.let { append(" (").append(res.getString(R.string.person_born_as, it)).append(")") }
                    }
                    writer.paragraph(head, namePaint, gapAfter = 2f, keepWithNext = true)
                    // Each line with the date in it, for the calendar reminder under it.
                    val lines = mutableListOf<Pair<String, GenDate?>>()
                    val birth = index.birth(id)
                    val death = index.death(id)
                    birth?.let { e -> labels.dateAndPlace(e, index).takeIf { it.isNotEmpty() }?.let { lines += "∗ $it" to e.date } }
                    death?.let { e -> lines += "† " + labels.dateAndPlace(e, index) to e.date }
                    // Every other event, alternatives included, with its own name.
                    index.shownEvents(id).filter { it != birth && it != death }.forEach { e ->
                        val details = listOf(labels.dateAndPlace(e, index), e.description.orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")
                        lines += labels.eventType(e) + (if (details.isNotEmpty()) ": $details" else "") to e.date
                    }
                    val (a, b) = index.parents(id)
                    listOfNotNull(a, b).takeIf { it.isNotEmpty() }?.let { ps -> lines += res.getString(R.string.parents) + ": " + ps.joinToString(", ") { ref(it.id) } to null }
                    for (f in index.familiesAsPartner(id)) {
                        val spouse = index.spouse(f, id)
                        val marriage = index.events(f.id).firstOrNull { it.type == EventType.MARRIAGE }
                        if (spouse != null) {
                            lines += res.getString(R.string.book_partner) + ": " + ref(spouse.id) +
                                (marriage?.let { m -> labels.dateAndPlace(m, index).takeIf { it.isNotEmpty() }?.let { ", " + res.getString(R.string.family_married_on, it) } } ?: "") to
                                marriage?.date
                        }
                        val kids = index.children(f.id)
                        if (kids.isNotEmpty()) lines += res.getString(R.string.children) + ": " + kids.joinToString(", ") { ref(it.id) } to null
                    }
                    lines.forEach { (line, date) ->
                        val note = labels.calendarNote(date)
                        writer.paragraph(line, bodyPaint, gapAfter = if (note == null) 1f else 0f, indent = 12f, keepWithNext = note != null)
                        note?.let { writer.paragraph(it, calendarPaint, gapAfter = 1f, indent = 12f) }
                    }
                    // Dated notes first, as on the profile: "1937 – Napravio kuću".
                    index.notes(id).forEach { n ->
                        val date = labels.date(n.date)
                        val note = labels.calendarNote(n.date)
                        writer.paragraph(if (date.isEmpty()) n.text else "$date – ${n.text}", notePaint, gapAfter = if (note == null) 1f else 0f, indent = 12f, keepWithNext = note != null)
                        note?.let { writer.paragraph(it, calendarPaint, gapAfter = 1f, indent = 12f) }
                    }
                    writer.space(10f)
                }
            }
            writer.finish()
            doc.writeTo(out)
            return writer.pages
        } finally {
            doc.close()
        }
    }

    /** Lays paragraphs out over pages, splitting long ones between lines. */
    private inner class PageWriter(private val doc: PdfDocument, private val title: String) {
        var pages = 0
        private var page: PdfDocument.Page? = null
        private var y = 0f
        private val bottom = pageH - margin

        fun newPage() {
            finishPage()
            pages++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pages).create())
            y = margin
        }

        fun space(h: Float) { y += h }

        fun paragraph(text: String, paint: TextPaint, gapAfter: Float = 0f, indent: Float = 0f, keepWithNext: Boolean = false) {
            if (page == null) newPage()
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width - indent.toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.15f).build()
            // A heading should not be the last line of a page.
            val needed = if (keepWithNext) layout.height + 3 * bodyPaint.textSize * 1.4f else layout.height.toFloat()
            if (y + needed > bottom && y > margin) newPage()
            var line = 0
            while (line < layout.lineCount) {
                var last = line
                while (last < layout.lineCount && y + (layout.getLineBottom(last) - layout.getLineTop(line)) <= bottom) last++
                if (last == line) {
                    // Not even one line fits: next page (a line taller than a page is drawn anyway).
                    if (y > margin) { newPage(); continue } else last = line + 1
                }
                val c: Canvas = page!!.canvas
                val top = layout.getLineTop(line).toFloat()
                val height = layout.getLineBottom(last - 1) - top
                c.save()
                c.translate(margin + indent, y - top)
                c.clipRect(0f, top, width.toFloat(), top + height)
                layout.draw(c)
                c.restore()
                y += height
                line = last
                if (line < layout.lineCount) newPage()
            }
            y += gapAfter
        }

        fun finish() = finishPage()

        private fun finishPage() {
            page?.let {
                val c = it.canvas
                c.drawText("$title · $pages", margin, pageH - margin / 2, footerPaint)
                doc.finishPage(it)
            }
            page = null
        }
    }

    private fun paint(size: Float, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        color = Color.BLACK
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
}
