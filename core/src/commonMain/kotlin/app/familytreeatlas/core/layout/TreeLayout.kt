package app.familytreeatlas.core.layout

import app.familytreeatlas.core.model.TreeIndex
import kotlin.math.max
import kotlin.math.min

enum class LayoutMode {
    /** Root at the bottom, parents above. */
    ANCESTORS,

    /** Root at the top with partners beside, children below. */
    DESCENDANTS,

    /** Ancestors above the root and descendants below (SPEC §6). */
    HOURGLASS,
}

/** Sizes in layout units (think dp on screen, points in PDF). */
data class LayoutStyle(
    val boxWidth: Double = 168.0,
    val boxHeight: Double = 64.0,
    /** Between neighbouring boxes of different families or subtrees. */
    val siblingGap: Double = 20.0,
    /** Between partners in a row. */
    val spouseGap: Double = 20.0,
    /** Between rows (generations); connector lines run here. */
    val generationGap: Double = 56.0,
)

data class Point(val x: Double, val y: Double)

/** A straight line, horizontal or vertical. */
data class LayoutLine(val from: Point, val to: Point)

data class LayoutBox(
    val personId: String,
    /** Top-left corner. */
    val x: Double,
    val y: Double,
    /** 0 for the root, negative for ancestors (-1 = parents), positive for descendants. */
    val generation: Int,
    val isRoot: Boolean,
    /** The person is drawn elsewhere in this chart too; their relatives are shown there. */
    val repeated: Boolean = false,
    /** Has parents that are not shown (generation limit or repeated). */
    val moreAbove: Boolean = false,
    /** Has children that are not shown. */
    val moreBelow: Boolean = false,
    /** Shown only as the partner of someone on a connection path, not on the path itself. */
    val context: Boolean = false,
)

/**
 * Positions of person boxes and connector lines, shared by the on-screen tree and the SVG, PDF
 * and PNG exports so they always look the same (SPEC §4.1). Coordinates start at (0, 0).
 */
data class TreeLayout(
    val boxes: List<LayoutBox>,
    val lines: List<LayoutLine>,
    val width: Double,
    val height: Double,
    val style: LayoutStyle,
) {
    /** The box at a point, for taps. */
    fun boxAt(x: Double, y: Double): LayoutBox? =
        boxes.lastOrNull { x >= it.x && x <= it.x + style.boxWidth && y >= it.y && y <= it.y + style.boxHeight }

    /** The main box of a person: the root, or the first one that is not a repeat. */
    fun boxOf(personId: String): LayoutBox? =
        boxes.filter { it.personId == personId }.let { list -> list.firstOrNull { it.isRoot } ?: list.firstOrNull { !it.repeated } ?: list.firstOrNull() }

    companion object {
        val EMPTY = TreeLayout(emptyList(), emptyList(), 0.0, 0.0, LayoutStyle())
    }
}

object TreeLayouts {
    /**
     * Lays out the chart around [rootId].
     *
     * @param generationsUp ancestor generations to show (parents = 1).
     * @param generationsDown descendant generations to show (children = 1).
     */
    fun layout(
        index: TreeIndex,
        rootId: String,
        mode: LayoutMode,
        generationsUp: Int = 4,
        generationsDown: Int = 4,
        style: LayoutStyle = LayoutStyle(),
        branch: Branch? = null,
    ): TreeLayout {
        if (rootId !in index.persons) return TreeLayout.EMPTY.copy(style = style)
        val out = Canvas()
        when (mode) {
            LayoutMode.ANCESTORS -> Ancestors(index, style, generationsUp, branch).place(rootId, out)
            LayoutMode.DESCENDANTS -> Descendants(index, style, generationsDown).place(rootId, 0.0, out)
            LayoutMode.HOURGLASS -> {
                val down = Canvas()
                val rootX = Descendants(index, style, generationsDown).place(rootId, 0.0, down)
                val up = Canvas()
                val ancRootX = Ancestors(index, style, generationsUp).place(rootId, up)
                val dx = rootX - ancRootX
                val ancRoot = up.boxes.first { it.isRoot }
                out.boxes += down.boxes.map { if (it.isRoot) it.copy(moreAbove = ancRoot.moreAbove) else it }
                out.lines += down.lines
                out.boxes += up.boxes.filter { !it.isRoot }.map { it.copy(x = it.x + dx) }
                out.lines += up.lines.map { LayoutLine(Point(it.from.x + dx, it.from.y), Point(it.to.x + dx, it.to.y)) }
            }
        }
        return out.finish(style)
    }

    /**
     * The whole tree as one chart: a descendant chart from every oldest ancestor whose line is not
     * already fully shown, largest first, packed in rows. Everyone appears at least once; people who
     * married into a line also appear in their own parents' chart.
     */
    fun wholeTree(index: TreeIndex, style: LayoutStyle = LayoutStyle()): TreeLayout {
        val order = index.file.persons.filter { it.id in index.persons }.map { it.id }
        val roots = order.filter { index.parents(it) == (null to null) }
        val sizes = roots.associateWith { descendantsAndSelf(index, it).size }
        val placed = HashSet<String>()
        val charts = mutableListOf<TreeLayout>()
        for (root in roots.sortedByDescending { sizes[it] }) {
            if (placed.containsAll(descendantsAndSelf(index, root))) continue
            val chart = layout(index, root, LayoutMode.DESCENDANTS, 0, ALL_GENERATIONS, style)
            charts += chart
            chart.boxes.mapTo(placed) { it.personId }
        }
        // Only bad data (a cycle with no oldest ancestor) leaves anyone out.
        for (id in order) if (id !in placed) {
            val chart = layout(index, id, LayoutMode.DESCENDANTS, 0, ALL_GENERATIONS, style)
            charts += chart
            chart.boxes.mapTo(placed) { it.personId }
        }
        return pack(charts, style)
    }

    /** Practically unlimited generations. */
    const val ALL_GENERATIONS = 200

    private fun descendantsAndSelf(index: TreeIndex, id: String): Set<String> {
        val seen = LinkedHashSet<String>()
        val stack = ArrayDeque(listOf(id))
        while (stack.isNotEmpty()) {
            val p = stack.removeLast()
            if (!seen.add(p)) continue
            index.childrenOf(p).forEach { stack.addLast(it.id) }
        }
        return seen
    }

    /** Places charts left to right in rows of about equal width, so a poster is not a long strip. */
    private fun pack(charts: List<TreeLayout>, style: LayoutStyle): TreeLayout {
        if (charts.isEmpty()) return TreeLayout.EMPTY.copy(style = style)
        if (charts.size == 1) return charts.single()
        val gapX = style.siblingGap * 4
        val gapY = style.generationGap * 2
        val area = charts.sumOf { it.width * it.height }
        val rowWidth = max(charts.maxOf { it.width }, kotlin.math.sqrt(area) * 1.6)
        val out = Canvas()
        var x = 0.0
        var y = 0.0
        var rowHeight = 0.0
        for (c in charts.sortedByDescending { it.width * it.height }) {
            if (x > 0 && x + c.width > rowWidth) { x = 0.0; y += rowHeight + gapY; rowHeight = 0.0 }
            out.boxes += c.boxes.map { it.copy(x = it.x + x, y = it.y + y) }
            out.lines += c.lines.map { LayoutLine(Point(it.from.x + x, it.from.y + y), Point(it.to.x + x, it.to.y + y)) }
            x += c.width + gapX
            rowHeight = max(rowHeight, c.height)
        }
        return out.finish(style)
    }
}

/** Which parent's ancestors a "branch" chart follows (SPEC §8.3). */
enum class Branch {
    /** Through partner 1 of the birth family (usually the father). */
    FIRST_PARENT,

    /** Through partner 2 (usually the mother). */
    SECOND_PARENT,
}

/** Collects boxes and lines, then moves them so the chart starts at (0, 0). */
internal class Canvas {
    val boxes = mutableListOf<LayoutBox>()
    val lines = mutableListOf<LayoutLine>()

    fun line(x1: Double, y1: Double, x2: Double, y2: Double) {
        if (x1 != x2 || y1 != y2) lines += LayoutLine(Point(x1, y1), Point(x2, y2))
    }

    fun finish(style: LayoutStyle): TreeLayout {
        if (boxes.isEmpty()) return TreeLayout.EMPTY.copy(style = style)
        val minX = min(boxes.minOf { it.x }, lines.minOfOrNull { min(it.from.x, it.to.x) } ?: Double.MAX_VALUE)
        val minY = min(boxes.minOf { it.y }, lines.minOfOrNull { min(it.from.y, it.to.y) } ?: Double.MAX_VALUE)
        val maxX = max(boxes.maxOf { it.x + style.boxWidth }, lines.maxOfOrNull { max(it.from.x, it.to.x) } ?: 0.0)
        val maxY = max(boxes.maxOf { it.y + style.boxHeight }, lines.maxOfOrNull { max(it.from.y, it.to.y) } ?: 0.0)
        return TreeLayout(
            boxes = boxes.map { it.copy(x = it.x - minX, y = it.y - minY) },
            lines = lines.map { LayoutLine(Point(it.from.x - minX, it.from.y - minY), Point(it.to.x - minX, it.to.y - minY)) },
            width = maxX - minX,
            height = maxY - minY,
            style = style,
        )
    }
}

internal fun rowY(style: LayoutStyle, generation: Int) = generation * (style.boxHeight + style.generationGap)

/** Pedigree: each person's parents side by side above them, the child centred below. */
private class Ancestors(val index: TreeIndex, val s: LayoutStyle, val maxUp: Int, val branch: Branch? = null) {
    private class Node(val id: String, val gen: Int, val repeated: Boolean, val more: Boolean, val parents: List<Node>, val width: Double)

    private val seen = HashSet<String>()

    fun place(rootId: String, out: Canvas): Double = place(build(rootId, 0, emptySet()), 0.0, out)

    private fun build(id: String, gen: Int, path: Set<String>): Node {
        val repeated = !seen.add(id)
        val (p1, p2) = index.parents(id)
        val chosen = when {
            gen != 0 || branch == null -> listOf(p1, p2)
            branch == Branch.FIRST_PARENT -> listOf(p1)
            else -> listOf(p2)
        }
        val ids = chosen.mapNotNull { it?.id }.filter { it != id && it !in path }
        val expand = !repeated && -gen < maxUp
        val parents = if (expand) ids.map { build(it, gen - 1, path + id) } else emptyList()
        val width = max(s.boxWidth, parents.sumOf { it.width } + s.siblingGap * (parents.size - 1).coerceAtLeast(0))
        return Node(id, gen, repeated, more = !expand && ids.isNotEmpty(), parents, width)
    }

    /** Places [n] in the slot starting at [left]; returns the centre x of its box. */
    private fun place(n: Node, left: Double, out: Canvas): Double {
        val parentsWidth = n.parents.sumOf { it.width } + s.siblingGap * (n.parents.size - 1).coerceAtLeast(0)
        var x = left + (n.width - parentsWidth) / 2
        val centers = n.parents.map { p -> place(p, x, out).also { x += p.width + s.siblingGap } }
        val cx = if (centers.isEmpty()) left + n.width / 2 else (centers.first() + centers.last()) / 2
        val y = rowY(s, n.gen)
        out.boxes += LayoutBox(n.id, cx - s.boxWidth / 2, y, n.gen, isRoot = n.gen == 0, repeated = n.repeated, moreAbove = n.more)
        if (centers.isNotEmpty()) {
            val midY = y - s.generationGap / 2
            val parentBottom = rowY(s, n.gen - 1) + s.boxHeight
            out.line(cx, y, cx, midY)
            out.line(centers.first(), midY, centers.last(), midY)
            centers.forEach { out.line(it, midY, it, parentBottom) }
        }
        return cx
    }
}

/**
 * Descendants: each person with their partners to the right, and the children of each
 * partnership below. A first partner is joined by a line between the boxes; later partners by
 * a bracket under the row.
 *
 * Subtrees are packed by their contours (Reingold-Tilford style): a sibling's subtree moves left
 * until it would touch the one before it in *some* row, so a shallow branch can sit above the
 * wide generations of its neighbour. This keeps posters of large trees much narrower.
 */
private class Descendants(val index: TreeIndex, val s: LayoutStyle, val maxDown: Int) {
    private class Union(val spouseId: String?, val spouseRepeated: Boolean, val children: List<Node>)

    private class Node(val id: String, val gen: Int, val repeated: Boolean, val more: Boolean, val unions: List<Union>) {
        val spouseCount = unions.count { it.spouseId != null }
        val children = unions.flatMap { it.children }
        var rowWidth = 0.0

        // Relative placement, filled by shape(): row start, child offsets, and per-row extents.
        var rowLeft = 0.0
        var childOffsets = DoubleArray(0)
        val contour = mutableListOf<DoubleArray>() // [left, right] per row, row 0 = this person
    }

    private val seen = HashSet<String>()

    fun place(rootId: String, left: Double, out: Canvas): Double {
        val root = build(rootId, 0, emptySet())
        shape(root)
        return placeAt(root, left, out)
    }

    private fun build(id: String, gen: Int, path: Set<String>): Node {
        val repeated = !seen.add(id)
        val families = index.familiesAsPartner(id)
        val hasChildren = families.any { index.childLinks(it.id).isNotEmpty() }
        val expand = !repeated && gen < maxDown
        val unions = if (repeated) emptyList() else families.mapNotNull { f ->
            val spouse = index.spouse(f, id)
            val spouseRepeated = spouse != null && !seen.add(spouse.id)
            val kids = if (!expand) emptyList() else index.children(f.id)
                .filter { it.id != id && it.id !in path }
                .map { build(it.id, gen + 1, path + id) }
            Union(spouse?.id, spouseRepeated, kids).takeIf { spouse != null || kids.isNotEmpty() }
        }
        val node = Node(id, gen, repeated, more = hasChildren && unions.none { it.children.isNotEmpty() }, unions)
        node.rowWidth = s.boxWidth * (1 + node.spouseCount) + s.spouseGap * node.spouseCount
        return node
    }

    /** Bottom-up: packs the children's subtrees by contour and centres the row over them. */
    private fun shape(n: Node) {
        n.children.forEach { shape(it) }
        val rows = mutableListOf<DoubleArray>() // contour of the children, row 0 = children's row
        n.childOffsets = DoubleArray(n.children.size)
        n.children.forEachIndexed { i, k ->
            var offset = 0.0
            if (rows.isNotEmpty()) {
                offset = Double.NEGATIVE_INFINITY
                for (d in 0 until minOf(rows.size, k.contour.size)) offset = max(offset, rows[d][1] + s.siblingGap - k.contour[d][0])
            }
            n.childOffsets[i] = offset
            k.contour.forEachIndexed { d, (l, r) ->
                if (d < rows.size) {
                    rows[d][0] = min(rows[d][0], l + offset)
                    rows[d][1] = max(rows[d][1], r + offset)
                } else {
                    rows += doubleArrayOf(l + offset, r + offset)
                }
            }
        }
        if (n.children.isNotEmpty()) {
            fun personCenter(i: Int) = n.childOffsets[i] + n.children[i].rowLeft + s.boxWidth / 2
            val center = (personCenter(0) + personCenter(n.children.lastIndex)) / 2
            // The couple's midpoint (or the person, if single) goes over the children.
            val anchor = if (n.unions.firstOrNull()?.spouseId != null) s.boxWidth + s.spouseGap / 2 else s.boxWidth / 2
            n.rowLeft = center - anchor
        }
        n.contour.clear()
        n.contour += doubleArrayOf(n.rowLeft, n.rowLeft + n.rowWidth)
        n.contour += rows
    }

    /** Top-down: absolute positions, boxes and connector lines. Returns the person's centre x. */
    private fun placeAt(n: Node, origin: Double, out: Canvas): Double {
        val y = rowY(s, n.gen)
        val rowLeft = origin + n.rowLeft
        val personCx = rowLeft + s.boxWidth / 2
        out.boxes += LayoutBox(n.id, rowLeft, y, n.gen, isRoot = n.gen == 0, repeated = n.repeated, moreBelow = n.more)

        var childIndex = 0
        var spouseIndex = 0
        n.unions.forEachIndexed { unionIndex, u ->
            // Where the line to this union's children starts.
            val drop: Point = if (u.spouseId != null) {
                val sx = rowLeft + (spouseIndex + 1) * (s.boxWidth + s.spouseGap)
                val spouseCx = sx + s.boxWidth / 2
                out.boxes += LayoutBox(u.spouseId, sx, y, n.gen, isRoot = false, repeated = u.spouseRepeated)
                val p = if (spouseIndex == 0) {
                    val midY = y + s.boxHeight / 2
                    out.line(rowLeft + s.boxWidth, midY, sx, midY)
                    Point(rowLeft + s.boxWidth + s.spouseGap / 2, midY)
                } else {
                    val bracketY = y + s.boxHeight + 6.0 * spouseIndex
                    out.line(personCx, y + s.boxHeight, personCx, bracketY)
                    out.line(personCx, bracketY, spouseCx, bracketY)
                    out.line(spouseCx, bracketY, spouseCx, y + s.boxHeight)
                    Point((personCx + spouseCx) / 2, bracketY)
                }
                spouseIndex++
                p
            } else {
                Point(personCx, y + s.boxHeight)
            }

            if (u.children.isNotEmpty()) {
                val centers = u.children.map { c -> placeAt(c, origin + n.childOffsets[childIndex++], out) }
                val barY = y + s.boxHeight + s.generationGap / 2 + 4.0 * unionIndex
                val childTop = rowY(s, n.gen + 1)
                out.line(drop.x, drop.y, drop.x, barY)
                out.line(min(drop.x, centers.first()), barY, max(drop.x, centers.last()), barY)
                centers.forEach { out.line(it, barY, it, childTop) }
            }
        }
        return personCx
    }
}
