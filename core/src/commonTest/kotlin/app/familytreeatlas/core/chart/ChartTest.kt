package app.familytreeatlas.core.chart

import app.familytreeatlas.core.layout.Branch
import app.familytreeatlas.core.layout.TreeLayout
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.event
import app.familytreeatlas.core.model.sampleTree
import app.familytreeatlas.core.model.validate
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.core.sample.SampleTrees
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

private fun assertNoOverlap(l: TreeLayout) {
    val w = l.style.boxWidth
    val h = l.style.boxHeight
    val boxes = l.boxes.sortedBy { it.x }
    for (i in boxes.indices) {
        var j = i + 1
        while (j < boxes.size && boxes[j].x < boxes[i].x + w - 1e-6) {
            val a = boxes[i]
            val b = boxes[j]
            if (a.y < b.y + h - 1e-6 && b.y < a.y + h - 1e-6) fail("overlap: $a / $b")
            j++
        }
    }
}

class SampleTreeTest {
    @Test
    fun generatesAValidTreeOfTheAskedSize() {
        val tree = SampleTrees.generate(600, seed = 7)
        assertTrue(tree.persons.size in 600..602, "${tree.persons.size}")
        assertEquals(emptyList(), validate(tree))
        assertTrue(tree.events.any { it.type == EventType.DEATH })
    }
}

class ScopeTest {
    private val tree = SampleTrees.generate(600, seed = 7)
    private val index = TreeIndex(tree)

    @Test
    fun wholeTreeShowsEveryoneWithoutOverlap() {
        val layout = ChartScope.WholeTree.layout(index)
        assertEquals(index.persons.keys, layout.boxes.map { it.personId }.toSet())
        assertNoOverlap(layout)
    }

    @Test
    fun separateFamiliesArePackedInRows() {
        // 20 unrelated couples with a child each: rows, not one long strip.
        var t = app.familytreeatlas.core.model.TreeFile(tree = app.familytreeatlas.core.model.Tree("t", "T"))
        repeat(20) {
            val e = app.familytreeatlas.core.model.TreeEditor(t, null)
            val dad = e.person("Dad$it", sex = Sex.M)
            t = t.withRecords(listOf(dad))
            t = t.withRecords(app.familytreeatlas.core.model.TreeEditor(t, null).addSpouse(dad.id, e.person("Mom$it", sex = Sex.F)))
            t = t.withRecords(app.familytreeatlas.core.model.TreeEditor(t, null).addChild(dad.id, e.person("Kid$it")))
        }
        val layout = ChartScope.WholeTree.layout(TreeIndex(t))
        assertEquals(60, layout.boxes.size)
        assertNoOverlap(layout)
        val ratio = layout.width / layout.height
        assertTrue(ratio in 0.5..4.0, "aspect $ratio (${layout.width} x ${layout.height})")
    }

    @Test
    fun branchFollowsOneParent() {
        val home = tree.tree.homePersonId!!
        val (p1, p2) = index.parents(home)
        val father = ChartScope.BranchOf(home, Branch.FIRST_PARENT).layout(index).boxes.map { it.personId }.toSet()
        val mother = ChartScope.BranchOf(home, Branch.SECOND_PARENT).layout(index).boxes.map { it.personId }.toSet()
        requireNotNull(p1); requireNotNull(p2)
        assertTrue(p1.id in father && p2.id !in father)
        assertTrue(p2.id in mother && p1.id !in mother)
    }

    @Test
    fun generationsLimitBothWays() {
        val home = tree.tree.homePersonId!!
        val l = ChartScope.Generations(home, 2).layout(index)
        assertTrue(l.boxes.all { it.generation in -2..2 })
        assertNoOverlap(l)
    }
}

class PrivacyTest {
    @Test
    fun livingPersonsKeepOnlyAPlaceInTheTree() {
        val base = sampleTree()
        // Petar was born in 1990 and has no death: living. Milan and Jelena have no data at all,
        // which also counts as living, so give them a death.
        val tree = base.copy(
            events = base.events + listOf(
                event("pb", "petar", EventType.BIRTH, GenDate(year = 1990)),
                event("md", "milan", EventType.DEATH, GenDate(year = 1950)),
                event("jd", "jelena", EventType.DEATH, GenDate(year = 1960)),
            ),
            persons = base.persons.map { if (it.id == "petar") it.copy(nickname = "Pera", birthSurname = "X") else it },
            notes = base.notes + base.notes.single().copy(id = "pn", ownerId = "petar"),
            media = base.media.map { it.copy(personIds = listOf("milan", "petar")) },
        )
        val hidden = Privacy.hideLiving(tree, 2026, "Living")
        val petar = hidden.persons.single { it.id == "petar" }
        assertEquals("Living", petar.givenNames)
        assertEquals(null to null, petar.surname to petar.nickname)
        assertEquals(Sex.M, petar.sex)
        assertFalse(hidden.events.any { it.ownerId == "petar" })
        assertFalse(hidden.notes.any { it.ownerId == "petar" })
        assertEquals(listOf("milan"), hidden.media.single().personIds)
        // The dead keep everything, and the family structure is intact.
        assertEquals(base.persons.first { it.id == "milan" }, hidden.persons.first { it.id == "milan" })
        assertEquals(TreeIndex(tree).parents("petar").let { it.first?.id to it.second?.id }, TreeIndex(hidden).parents("petar").let { it.first?.id to it.second?.id })
        assertEquals(emptyList(), validate(hidden))
    }

    @Test
    fun kumstvaOfLivingPersonsAreHidden() {
        // Stevan, the kum, has no data, so he counts as living, and so does Petar.
        assertEquals(emptyList(), Privacy.hideLiving(sampleTree(), 2026, "Living").associations)

        val base = sampleTree()
        val tree = base.copy(
            events = base.events + listOf(
                event("jd", "jelena", EventType.DEATH, GenDate(year = 1960)),
                event("sd", "stevan", EventType.DEATH, GenDate(year = 1950)),
            ),
        )
        val hidden = Privacy.hideLiving(tree, 2026, "Living")
        assertEquals(listOf("wedding-kum"), hidden.associations.map { it.id }, "living Petar's kum goes; his parents' wedding kum stays")
        assertEquals(emptyList(), validate(hidden))
    }

    @Test
    fun marriageOfALivingPersonIsHidden() {
        // Milan was born about 1890, so he is not living; Jelena has no data, so she is.
        val hidden = Privacy.hideLiving(sampleTree(), 2026, "Living")
        assertFalse(hidden.events.any { it.type == EventType.MARRIAGE })
        assertEquals("Living", hidden.persons.single { it.id == "jelena" }.givenNames)
        assertTrue(hidden.events.any { it.id == "birth" }, "Milan's own birth stays")
        assertEquals(listOf("kragujevac"), hidden.places.map { it.id })
        assertEquals(emptyList(), validate(hidden))
    }
}

class SvgExportTest {
    @Test
    fun drawsEveryBoxWithEscapedText() {
        val tree = sampleTree().let { t -> t.copy(persons = t.persons.map { if (it.id == "petar") it.copy(givenNames = "Petar <& \"Pera\">") else it }) }
        val index = TreeIndex(tree)
        val layout = ChartScope.Descendants("milan").layout(index)
        val svg = SvgExport.render(
            layout,
            text = { id -> index.person(id)!!.let { BoxText(it.givenNames.orEmpty(), it.surname.orEmpty(), "1890", it.sex) } },
            title = "Petrovići & co",
            focusId = "milan",
        )
        assertTrue(svg.startsWith("<?xml"))
        assertTrue(svg.trimEnd().endsWith("</svg>"))
        assertEquals(layout.boxes.size + 1, Regex("<rect ").findAll(svg).count()) // + background
        assertTrue("Petrovići &amp; co" in svg)
        assertTrue("Petar &lt;&amp; &quot;Pera&quot;&gt;" in svg)
        assertTrue("stroke-width=\"3\"" in svg, "focus person is outlined")
    }

    @Test
    fun longTextIsShortened() {
        assertEquals("Short", ChartText.fit("Short", 152.0, 13.0))
        val fitted = ChartText.fit("Aleksandar Konstantin Maksimilijan", 152.0, 13.0)
        assertTrue(fitted.endsWith("…") && fitted.length <= 21, fitted)
    }
}
