package app.familytreeatlas.core.layout

import app.familytreeatlas.core.kinship.Connection
import app.familytreeatlas.core.kinship.Connections
import app.familytreeatlas.core.kinship.StepKind
import app.familytreeatlas.core.model.ParentSide
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.Tree
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.core.sample.SampleTrees
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The chart of a connection between chosen people (SPEC §6). */
class ConnectionLayoutTest {
    private var tree = TreeFile(tree = Tree("t", "T"))
    private val editor get() = TreeEditor(tree, null, now = { "2026-01-01T00:00:00.000Z" })
    private fun apply(r: List<Record>) { tree = tree.withRecords(r) }
    private fun add(name: String, sex: Sex = Sex.U): Person = editor.person(name, sex = sex).also { apply(listOf(it)) }
    private fun parent(of: Person, name: String, sex: Sex) = editor.person(name, sex = sex).also { apply(editor.addParent(of.id, it)) }
    private fun sibling(of: Person, name: String, sex: Sex = Sex.U) = editor.person(name, sex = sex).also { apply(editor.addSibling(of.id, it)) }
    private fun spouse(of: Person, name: String, sex: Sex) = editor.person(name, sex = sex).also { apply(editor.addSpouse(of.id, it)) }
    private fun child(of: Person, name: String) = editor.person(name).also { apply(editor.addChild(of.id, it)) }

    private fun chart(vararg people: Person): Pair<Connection, TreeLayout> {
        val index = TreeIndex(tree)
        val c = Connections.find(index, people.map { it.id })
        return c to TreeLayouts.connection(index, c).also { checkChart(index, c, it, "") }
    }

    private fun TreeLayout.at(p: Person) = boxes.single { it.personId == p.id }

    @Test
    fun cousinsHangFromTheGrandparents() {
        val me = add("me")
        val dad = parent(me, "dad", Sex.M)
        val grandpa = parent(dad, "grandpa", Sex.M)
        val grandma = parent(dad, "grandma", Sex.F)
        val aunt = sibling(dad, "aunt", Sex.F)
        val cousin = child(aunt, "cousin")

        val (_, l) = chart(me, cousin)
        assertEquals(l.at(dad).y, l.at(aunt).y)
        assertEquals(l.at(me).y, l.at(cousin).y)
        assertTrue(l.at(dad).y < l.at(me).y)
        assertTrue(l.at(grandpa).y < l.at(dad).y)
        assertTrue(l.at(grandpa).context && l.at(grandma).context, "the grandparents are shown as the couple the path goes through")
        assertTrue(!l.at(me).context && !l.at(aunt).context)
        assertEquals(6, l.boxes.size)
    }

    @Test
    fun theOtherParentStandsBesideAsContext() {
        val me = add("me")
        val dad = parent(me, "dad", Sex.M)
        val mom = parent(me, "mom", Sex.F)

        val (_, l) = chart(me, dad)
        assertTrue(l.at(mom).context)
        assertEquals(l.at(dad).y, l.at(mom).y)
        assertEquals(3, l.boxes.size)
    }

    @Test
    fun aSpousesParentsStandAboveTheSpouse() {
        val me = add("me")
        val myDad = parent(me, "my dad", Sex.M)
        val wife = spouse(me, "wife", Sex.F)
        val herDad = parent(wife, "her dad", Sex.M)

        val (c, l) = chart(myDad, herDad)
        assertEquals(listOf(StepKind.CHILD, StepKind.SPOUSE, StepKind.PARENT), c.steps.map { it.kind })
        assertEquals(l.at(myDad).y, l.at(herDad).y)
        assertEquals(l.at(me).y, l.at(wife).y)
        assertTrue(l.at(myDad).y < l.at(me).y)
        assertTrue(abs(l.at(herDad).x - l.at(wife).x) < abs(l.at(herDad).x - l.at(me).x), "her dad stands over her, not over me")
    }

    @Test
    fun halfSiblingsHangFromBothFamiliesOfTheParent() {
        val me = add("me")
        val dad = parent(me, "dad", Sex.M)
        parent(me, "mom", Sex.F)
        val half = editor.person("half").also { apply(editor.addHalfSibling(me.id, it, ParentSide.FATHER)) }
        val (_, l) = chart(me, half)
        assertTrue(l.at(dad).y < l.at(me).y)
        assertEquals(l.at(me).y, l.at(half).y)
    }

    @Test
    fun siblingsWithoutParentsShareABar() {
        val me = add("me")
        val sister = sibling(me, "sister", Sex.F)
        val (_, l) = chart(me, sister)
        assertEquals(2, l.boxes.size)
        val bar = l.lines.single { it.from.y == it.to.y }
        val centres = listOf(l.at(me), l.at(sister)).map { it.x + l.style.boxWidth / 2 }.sorted()
        assertEquals(centres, listOf(bar.from.x, bar.to.x).sorted())
    }

    @Test
    fun oneChosenPersonIsOneBox() {
        val me = add("me")
        val (_, l) = chart(me)
        assertEquals(listOf(me.id), l.boxes.map { it.personId })
        assertEquals(emptyList(), l.lines)
    }

    @Test
    fun randomConnectionsInALargeTreeAreClean() {
        val file = SampleTrees.generate(600, seed = 11)
        val index = TreeIndex(file)
        val ids = index.persons.keys.toList()
        val random = Random(3)
        repeat(40) { round ->
            val chosen = List(if (round % 4 == 0) 3 else 2) { ids.random(random) }
            val c = Connections.find(index, chosen)
            val l = TreeLayouts.connection(index, c)
            checkChart(index, c, l, "round $round")
            for (step in c.steps) {
                val from = l.boxes.single { it.personId == step.fromId }
                val to = l.boxes.single { it.personId == step.toId }
                when (step.kind) {
                    StepKind.PARENT -> assertTrue(to.y < from.y, "round $round: parent above")
                    StepKind.CHILD -> assertTrue(to.y > from.y, "round $round: child below")
                    StepKind.SPOUSE, StepKind.SIBLING -> assertEquals(from.y, to.y, "round $round: same row")
                }
            }
        }
    }

    /**
     * Each person once, no overlapping boxes or bars (two bars on one level would read as one
     * family), and a line down to the top of every child on the path.
     */
    internal fun checkChart(index: TreeIndex, c: Connection, l: TreeLayout, context: String) {
        assertNoOverlap(l, context)
        val byPerson = l.boxes.groupBy { it.personId }
        assertTrue(byPerson.values.all { it.size == 1 }, "$context: someone is drawn twice")
        assertEquals(c.personIds, l.boxes.filter { !it.context }.map { it.personId }.toSet(), "$context: path people")
        for (b in l.boxes.filter { it.context }) {
            val partnerOf = c.familyIds.mapNotNull { index.families[it] }.filter { b.personId == it.partner1Id || b.personId == it.partner2Id }
            assertTrue(partnerOf.isNotEmpty(), "$context: a context box is a partner in a family on the path")
        }
        for (e in c.edges.filter { it.asChild }) {
            val box = byPerson.getValue(e.personId).single()
            val cx = box.x + l.style.boxWidth / 2
            assertTrue(
                l.lines.any { abs(it.from.x - cx) < 1e-6 && abs(it.to.x - cx) < 1e-6 && abs(maxOf(it.from.y, it.to.y) - box.y) < 1e-6 },
                "$context: no line down to ${e.personId}",
            )
        }
        val bars = l.lines.filter { it.from.y == it.to.y }.map { Triple(it.from.y, minOf(it.from.x, it.to.x), maxOf(it.from.x, it.to.x)) }
        for (i in bars.indices) for (j in i + 1 until bars.size) {
            val (y1, a1, b1) = bars[i]
            val (y2, a2, b2) = bars[j]
            assertTrue(y1 != y2 || a1 >= b2 - 1e-6 || a2 >= b1 - 1e-6, "$context: lines overlap at y=$y1: [$a1, $b1] and [$a2, $b2]")
        }
    }
}
