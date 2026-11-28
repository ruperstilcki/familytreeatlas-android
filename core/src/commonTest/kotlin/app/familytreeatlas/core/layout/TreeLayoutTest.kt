package app.familytreeatlas.core.layout

import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.Tree
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.withRecords
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

class TreeLayoutTest {
    private var tree = TreeFile(tree = Tree("t", "T"))
    private val editor get() = TreeEditor(tree, null, now = { "2026-01-01T00:00:00.000Z" })
    private fun apply(r: List<Record>) { tree = tree.withRecords(r) }
    private fun add(name: String, sex: Sex = Sex.U): Person = editor.person(name, sex = sex).also { apply(listOf(it)) }
    private fun parent(of: Person, name: String, sex: Sex) = editor.person(name, sex = sex).also { apply(editor.addParent(of.id, it)) }
    private fun child(of: Person, name: String, familyId: String? = null) = editor.person(name).also { apply(editor.addChild(of.id, it, familyId)) }
    private fun spouse(of: Person, name: String, sex: Sex) = editor.person(name, sex = sex).also { apply(editor.addSpouse(of.id, it)) }

    private fun layout(root: Person, mode: LayoutMode, up: Int = 4, down: Int = 4) =
        TreeLayouts.layout(TreeIndex(tree), root.id, mode, up, down)

    private fun TreeLayout.at(p: Person) = boxes.single { it.personId == p.id && !it.repeated }

    @Test
    fun ancestorsStandAboveWithFatherLeft() {
        val me = add("me")
        val dad = parent(me, "dad", Sex.M)
        val mom = parent(me, "mom", Sex.F)
        val grandpa = parent(dad, "grandpa", Sex.M)
        val l = layout(me, LayoutMode.ANCESTORS)

        assertEquals(4, l.boxes.size)
        assertTrue(l.at(dad).y < l.at(me).y)
        assertEquals(l.at(dad).y, l.at(mom).y)
        assertTrue(l.at(grandpa).y < l.at(dad).y)
        assertTrue(l.at(dad).x < l.at(mom).x)
        // The child is centred under its parents.
        val center = { b: LayoutBox -> b.x + l.style.boxWidth / 2 }
        assertEquals((center(l.at(dad)) + center(l.at(mom))) / 2, center(l.at(me)), 1e-9)
        assertEquals(0, l.at(me).generation)
        assertEquals(-2, l.at(grandpa).generation)
    }

    @Test
    fun descendantsHavePartnersBesideAndChildrenBelow() {
        val dad = add("dad", Sex.M)
        val mom = spouse(dad, "mom", Sex.F)
        val kid1 = child(dad, "kid1")
        val kid2 = child(dad, "kid2")
        val l = layout(dad, LayoutMode.DESCENDANTS)

        assertEquals(l.at(dad).y, l.at(mom).y)
        assertTrue(l.at(dad).x < l.at(mom).x)
        assertTrue(l.at(kid1).y > l.at(dad).y)
        assertEquals(l.at(kid1).y, l.at(kid2).y)
        assertEquals(1, l.at(kid1).generation)
    }

    @Test
    fun secondMarriageChildrenAreSeparate() {
        val dad = add("dad", Sex.M)
        spouse(dad, "first", Sex.F)
        spouse(dad, "second", Sex.F)
        val families = TreeIndex(tree).familiesAsPartner(dad.id)
        val a = child(dad, "a", families[0].id)
        val b = child(dad, "b", families[1].id)
        val l = layout(dad, LayoutMode.DESCENDANTS)
        assertEquals(5, l.boxes.size)
        assertTrue(l.at(a).x < l.at(b).x, "first marriage's children come first")
        assertNoOverlap(l)
    }

    @Test
    fun hourglassShowsRootOnceWithAncestorsAboveAndDescendantsBelow() {
        val me = add("me")
        val dad = parent(me, "dad", Sex.M)
        val kid = child(me, "kid")
        val l = layout(me, LayoutMode.HOURGLASS)

        assertEquals(1, l.boxes.count { it.personId == me.id })
        assertTrue(l.at(me).isRoot)
        assertTrue(l.at(dad).y < l.at(me).y)
        assertTrue(l.at(kid).y > l.at(me).y)
        // Root, parent and child line up vertically (single line of descent).
        assertEquals(l.at(dad).x, l.at(me).x, 1e-9)
        assertEquals(l.at(kid).x, l.at(me).x, 1e-9)
    }

    @Test
    fun generationLimitMarksHiddenRelatives() {
        val me = add("me")
        val dad = parent(me, "dad", Sex.M)
        parent(dad, "grandpa", Sex.M)
        val kid = child(me, "kid")
        child(kid, "grandkid")
        val l = layout(me, LayoutMode.HOURGLASS, up = 1, down = 1)

        assertEquals(3, l.boxes.size)
        assertTrue(l.at(dad).moreAbove)
        assertFalse(l.at(me).moreAbove)
        assertTrue(l.at(kid).moreBelow)
    }

    @Test
    fun rootWithNoRelativesAndUnknownRoot() {
        val me = add("me")
        val l = layout(me, LayoutMode.HOURGLASS)
        assertEquals(1, l.boxes.size)
        assertEquals(0.0, l.boxes[0].x)
        assertEquals(l.style.boxWidth, l.width)
        assertEquals(0, TreeLayouts.layout(TreeIndex(tree), "nobody", LayoutMode.ANCESTORS).boxes.size)
    }

    @Test
    fun cousinMarriageRepeatsInsteadOfLooping() {
        // Grandparents -> two children -> their children marry each other.
        val gp = add("gp", Sex.M)
        spouse(gp, "gm", Sex.F)
        val a = child(gp, "a")
        val b = child(gp, "b")
        val ca = child(a, "ca")
        val cb = child(b, "cb")
        apply(editor.addSpouse(ca.id, tree.persons.first { it.id == cb.id }.let { it }).drop(1)) // link existing persons
        val l = layout(gp, LayoutMode.DESCENDANTS)
        assertTrue(l.boxes.any { it.repeated })
        assertNoOverlap(l)
    }

    @Test
    fun brokenDataWithACycleTerminates() {
        // A person who is their own grandparent (bad import): layout must still finish.
        val a = add("a", Sex.M)
        val b = parent(a, "b", Sex.M)
        apply(editor.addParent(b.id, a).drop(1)) // a becomes b's parent too
        for (mode in LayoutMode.entries) {
            val l = layout(a, mode, up = 10, down = 10)
            assertTrue(l.boxes.size <= 4, "$mode: ${l.boxes.size}")
        }
    }

    @Test
    fun randomTreesNeverOverlap() {
        val random = Random(42)
        repeat(200) { round ->
            tree = TreeFile(tree = Tree("t", "T"))
            val people = mutableListOf(add("root", Sex.M))
            repeat(random.nextInt(1, 40)) {
                val p = people.random(random)
                val sex = if (random.nextBoolean()) Sex.M else Sex.F
                when (random.nextInt(3)) {
                    0 -> if (editor.canAddParent(p.id)) people += parent(p, "p", sex)
                    1 -> people += spouse(p, "s", sex)
                    else -> {
                        val families = TreeIndex(tree).familiesAsPartner(p.id)
                        people += child(p, "c", families.randomOrNull(random)?.id)
                    }
                }
            }
            for (mode in LayoutMode.entries) {
                val root = people.random(random)
                val l = layout(root, mode, up = random.nextInt(1, 6), down = random.nextInt(1, 6))
                assertNoOverlap(l, "round $round $mode")
                assertEquals(1, l.boxes.count { it.isRoot })
            }
        }
    }

    private fun assertNoOverlap(l: TreeLayout, context: String = "") {
        val w = l.style.boxWidth
        val h = l.style.boxHeight
        val boxes = l.boxes
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            val a = boxes[i]
            val b = boxes[j]
            val overlap = a.x < b.x + w - 1e-6 && b.x < a.x + w - 1e-6 && a.y < b.y + h - 1e-6 && b.y < a.y + h - 1e-6
            if (overlap) fail("$context: boxes overlap: $a and $b")
        }
        for (b in boxes) {
            assertTrue(b.x >= -1e-6 && b.y >= -1e-6 && b.x + w <= l.width + 1e-6 && b.y + h <= l.height + 1e-6, "$context: box outside bounds: $b")
        }
    }
}
