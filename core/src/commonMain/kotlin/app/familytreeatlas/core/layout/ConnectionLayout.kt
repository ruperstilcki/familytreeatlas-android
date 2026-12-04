package app.familytreeatlas.core.layout

import app.familytreeatlas.core.kinship.Connection
import app.familytreeatlas.core.model.TreeIndex
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The chart of a [Connection] (SPEC §6): only the people on the path, each once, one generation
 * per row. Partners of a family on the path stand side by side; a partner who is not on the path
 * is shown as a [LayoutBox.context] box. Lines are drawn as in the other charts.
 */
fun TreeLayouts.connection(index: TreeIndex, connection: Connection, style: LayoutStyle = LayoutStyle()): TreeLayout =
    if (connection.personIds.isEmpty()) TreeLayout.EMPTY.copy(style = style) else ConnectionLayout(index, connection, style).layout()

/**
 * Groups are rows of boxes joined by marriage: a family with its partners (a person married twice
 * gives one group of three). Groups are linked by parent–child lines; since the connection is a
 * tree, the groups form a tree too. They are packed like [Descendants], but by absolute row,
 * because a path also goes up (to a spouse's parents) after going down.
 */
private class ConnectionLayout(private val index: TreeIndex, private val c: Connection, private val s: LayoutStyle) {
    private class Group(val id: Int) {
        val persons = mutableListOf<String>()
        val families = mutableListOf<String>()
        var row = 0

        // Set by arrange(): boxes left to right, relative to the unit's left edge.
        val left = HashMap<String, Double>()
        var order: List<String> = emptyList()
        var width = 0.0
        val drops = HashMap<String, Drop>()
        val brackets = mutableListOf<Triple<String, String, Int>>()
    }

    /** Where the line to a family's children starts; [y] is null when no partner is shown. */
    private data class Drop(val x: Double, val y: Double?)

    /** A parent–child line between two groups: [family] is in [upper], its [child] in [lower]. */
    private data class Link(val upper: Int, val family: String, val lower: Int, val child: String)

    /** Placed groups and the occupied spans of each level (2 × row for boxes, 2 × row + 1 for lines below). */
    private class Shape {
        val unitX = HashMap<Int, Double>()
        val levels = HashMap<Int, MutableList<DoubleArray>>()

        fun add(level: Int, from: Double, to: Double) {
            levels.getOrPut(level) { mutableListOf() } += doubleArrayOf(min(from, to), max(from, to))
        }

        fun merge(other: Shape, dx: Double) {
            other.unitX.forEach { (u, x) -> unitX[u] = x + dx }
            other.levels.forEach { (level, spans) -> spans.forEach { add(level, it[0] + dx, it[1] + dx) } }
        }
    }

    private val bw = s.boxWidth
    private val bh = s.boxHeight

    /** Shown partners of each family on the path: on the path through it, or only beside it. */
    private val shownPartners = LinkedHashMap<String, List<String>>()
    private val contextIds = LinkedHashSet<String>()
    private val groups = mutableListOf<Group>()
    private val unitOf = HashMap<String, Group>() // "p:<id>" / "f:<id>"
    private val links = HashMap<Int, MutableList<Link>>()
    private val childRank = HashMap<String, Int>()

    fun layout(): TreeLayout {
        buildGroups()
        assignRows()
        buildLinks()
        val root = groups.minWith(compareBy<Group>({ it.row }, { u -> u.persons.minOfOrNull { rank(it) } ?: Int.MAX_VALUE }, { it.id }))
        val shape = shape(root, null)
        return draw(shape)
    }

    private fun rank(personId: String): Int = c.selected.indexOf(personId).let { if (it < 0) Int.MAX_VALUE else it }

    private fun buildGroups() {
        val partnerEdges = c.edges.filter { !it.asChild }.groupBy({ it.familyId }, { it.personId })
        for (f in c.familyIds) {
            val family = index.families[f] ?: continue
            val partners = listOfNotNull(family.partner1Id, family.partner2Id).distinct().filter { it in index.persons }
            shownPartners[f] = partners.filter { p ->
                when {
                    p in partnerEdges[f].orEmpty() -> true
                    // A partner off the path stands beside one family only, so the groups stay a tree.
                    p !in c.personIds && p !in contextIds -> { contextIds += p; true }
                    else -> false
                }
            }
        }
        // Union-find over families and the partners shown beside them.
        val parent = HashMap<String, String>()
        fun find(k: String): String {
            var r = k
            while (parent[r] != r) r = parent.getValue(r)
            return r
        }
        val keys = c.familyIds.map { "f:$it" } + (c.personIds + contextIds).map { "p:$it" }
        keys.forEach { parent[it] = it }
        shownPartners.forEach { (f, ps) -> ps.forEach { p -> parent[find("p:$p")] = find("f:$f") } }
        val byRoot = LinkedHashMap<String, Group>()
        for (k in keys) {
            val u = byRoot.getOrPut(find(k)) { Group(groups.size).also { groups += it } }
            unitOf[k] = u
            if (k.startsWith("f:")) u.families += k.substring(2) else u.persons += k.substring(2)
        }
    }

    private fun assignRows() {
        val byPerson = c.edges.groupBy { it.personId }
        val byFamily = c.edges.groupBy { it.familyId }
        val gen = HashMap<String, Int>()
        val start = "p:" + c.personIds.first()
        gen[start] = 0
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val k = queue.removeFirst()
            val g = gen.getValue(k)
            val id = k.substring(2)
            val next = if (k.startsWith("p:")) {
                byPerson[id].orEmpty().map { "f:${it.familyId}" to if (it.asChild) g - 1 else g }
            } else {
                byFamily[id].orEmpty().map { "p:${it.personId}" to if (it.asChild) g + 1 else g }
            }
            for ((n, ng) in next) if (n !in gen) { gen[n] = ng; queue.addLast(n) }
        }
        for (u in groups) {
            u.row = u.families.firstNotNullOfOrNull { gen["f:$it"] } ?: u.persons.firstNotNullOfOrNull { gen["p:$it"] } ?: 0
        }
    }

    private fun buildLinks() {
        for (e in c.edges) {
            if (!e.asChild) continue
            val upper = unitOf["f:${e.familyId}"] ?: continue
            val lower = unitOf["p:${e.personId}"] ?: continue
            if (upper === lower) continue
            val link = Link(upper.id, e.familyId, lower.id, e.personId)
            links.getOrPut(upper.id) { mutableListOf() } += link
            links.getOrPut(lower.id) { mutableListOf() } += link
        }
        for (f in c.familyIds) index.children(f).forEachIndexed { i, p -> childRank["$f/${p.id}"] = i }
    }

    /** Orders the unit's boxes; the person linked up to [parent] goes first (leftmost). */
    private fun arrange(u: Group, parent: Link?) {
        val familiesOf = u.persons.associateWith { p -> u.families.filter { p in shownPartners[it].orEmpty() } }
        val first = parent?.takeIf { it.lower == u.id }?.child
            ?: u.persons.firstOrNull { familiesOf.getValue(it).size <= 1 }
            ?: u.persons.firstOrNull()
        val order = mutableListOf<String>()
        fun visit(p: String) {
            if (p in order) return
            order += p
            for (f in familiesOf.getValue(p)) shownPartners.getValue(f).forEach { visit(it) }
        }
        first?.let { visit(it) }
        u.persons.forEach { visit(it) }
        u.order = order
        order.forEachIndexed { i, p -> u.left[p] = i * (bw + s.spouseGap) }
        u.width = if (order.isEmpty()) 0.0 else order.size * bw + (order.size - 1) * s.spouseGap
        u.brackets.clear()
        for (f in u.families) {
            val ps = shownPartners[f].orEmpty().sortedBy { order.indexOf(it) }
            u.drops[f] = when (ps.size) {
                0 -> Drop(0.0, null)
                1 -> Drop(u.left.getValue(ps[0]) + bw / 2, bh)
                else -> {
                    val (a, b) = ps
                    if (order.indexOf(b) - order.indexOf(a) == 1) {
                        Drop(u.left.getValue(b) - s.spouseGap / 2, bh / 2)
                    } else {
                        val k = u.brackets.size + 1
                        u.brackets += Triple(a, b, k)
                        Drop((u.left.getValue(a) + u.left.getValue(b)) / 2 + bw / 2, bh + BRACKET_STEP * k)
                    }
                }
            }
        }
    }

    /** Lays out [u] and everything linked to it except through [parent], in coordinates of its own. */
    private fun shape(u: Group, parent: Link?): Shape {
        arrange(u, parent)
        val out = Shape()

        // Children below, left to right, each as close to the one before as their shapes allow.
        val downs = links[u.id].orEmpty().filter { it != parent && it.upper == u.id }
            .sortedWith(compareBy({ u.drops.getValue(it.family).x }, { childRank["${it.family}/${it.child}"] ?: 0 }))
        val attach = ArrayList<Pair<Link, Double>>()
        for (l in downs) {
            val lower = groups[l.lower]
            val sub = shape(lower, l)
            val a = sub.unitX.getValue(lower.id) + lower.left.getValue(l.child) + bw / 2
            val desired = attach.lastOrNull()?.let { it.second + bw + s.siblingGap - a } ?: -a
            val o = sweep(out, sub, desired, right = true)
            out.merge(sub, o)
            attach += l to a + o
        }

        // This unit, centred over its children where there is room.
        val self = Shape().apply {
            unitX[u.id] = 0.0
            add(2 * u.row, 0.0, u.width)
            if (u.brackets.isNotEmpty()) add(2 * u.row + 1, 0.0, u.width)
        }
        val desired = if (attach.isEmpty()) 0.0 else {
            val drops = downs.map { u.drops.getValue(it.family).x }
            (attach.minOf { it.second } + attach.maxOf { it.second }) / 2 - (drops.min() + drops.max()) / 2
        }
        val ux = nearest(out, self, desired)
        out.merge(self, ux)
        for ((family, group) in attach.groupBy { it.first.family }) {
            val xs = group.map { it.second } + (ux + u.drops.getValue(family).x)
            out.add(2 * u.row + 1, xs.min(), xs.max())
        }

        // Parents above (e.g. a spouse's parents), each over the person they are linked to.
        val ups = links[u.id].orEmpty().filter { it != parent && it.lower == u.id }.sortedBy { u.left.getValue(it.child) }
        for (l in ups) {
            val upper = groups[l.upper]
            val sub = shape(upper, l)
            val a = sub.unitX.getValue(upper.id) + upper.drops.getValue(l.family).x
            val target = ux + u.left.getValue(l.child) + bw / 2
            val o = nearest(out, sub, target - a)
            out.merge(sub, o)
            out.add(2 * upper.row + 1, target, a + o)
        }
        return out
    }

    /** The offset closest to [desired] at which [shape] does not touch [placed]. */
    private fun nearest(placed: Shape, shape: Shape, desired: Double): Double {
        val r = sweep(placed, shape, desired, right = true)
        val l = sweep(placed, shape, desired, right = false)
        return if (abs(l - desired) < abs(r - desired)) l else r
    }

    /** Moves [shape] from [start] to the right (or left) until it keeps [LayoutStyle.siblingGap] from [placed] on every level. */
    private fun sweep(placed: Shape, shape: Shape, start: Double, right: Boolean): Double {
        val gap = s.siblingGap
        var o = start
        var moved = true
        while (moved) {
            moved = false
            for ((level, spans) in shape.levels) {
                val others = placed.levels[level] ?: continue
                for (a in spans) for (b in others) {
                    if (a[0] + o < b[1] + gap - EPS && b[0] < a[1] + o + gap - EPS) {
                        o = if (right) b[1] + gap - a[0] else b[0] - gap - a[1]
                        moved = true
                    }
                }
            }
        }
        return o
    }

    private fun draw(shape: Shape): TreeLayout {
        val out = Canvas()
        for (u in groups) {
            val ux = shape.unitX[u.id] ?: continue
            val y = rowY(s, u.row)
            for (p in u.order) {
                out.boxes += LayoutBox(p, ux + u.left.getValue(p), y, u.row, isRoot = false, context = p in contextIds)
            }
            // Partners: a line between neighbours, a bracket under the row otherwise.
            for (f in u.families) {
                val ps = shownPartners[f].orEmpty().sortedBy { u.order.indexOf(it) }
                if (ps.size != 2) continue
                val bracket = u.brackets.firstOrNull { it.first == ps[0] && it.second == ps[1] }
                if (bracket == null) {
                    out.line(ux + u.left.getValue(ps[0]) + bw, y + bh / 2, ux + u.left.getValue(ps[1]), y + bh / 2)
                } else {
                    val a = ux + u.left.getValue(ps[0]) + bw / 2
                    val b = ux + u.left.getValue(ps[1]) + bw / 2
                    val by = y + bh + BRACKET_STEP * bracket.third
                    out.line(a, y + bh, a, by)
                    out.line(a, by, b, by)
                    out.line(b, by, b, y + bh)
                }
            }
            // Children: from the couple down to a bar, then down to each child.
            val withChildren = u.families.filter { f -> links[u.id].orEmpty().any { it.upper == u.id && it.family == f } }
                .sortedBy { u.drops.getValue(it).x }
            withChildren.forEachIndexed { i, f ->
                val drop = u.drops.getValue(f)
                val dx = ux + drop.x
                val barY = y + bh + s.generationGap / 2 + BAR_STEP * i
                val childTop = rowY(s, u.row + 1)
                val xs = links.getValue(u.id).filter { it.upper == u.id && it.family == f }.mapNotNull { l ->
                    val lower = groups[l.lower]
                    shape.unitX[lower.id]?.let { it + lower.left.getValue(l.child) + bw / 2 }
                }
                if (drop.y != null) out.line(dx, y + drop.y, dx, barY)
                val all = if (drop.y != null) xs + dx else xs
                if (all.isNotEmpty()) out.line(all.min(), barY, all.max(), barY)
                xs.forEach { out.line(it, barY, it, childTop) }
            }
        }
        return out.finish(s)
    }

    private companion object {
        const val EPS = 1e-6
        const val BRACKET_STEP = 6.0
        const val BAR_STEP = 4.0
    }
}
