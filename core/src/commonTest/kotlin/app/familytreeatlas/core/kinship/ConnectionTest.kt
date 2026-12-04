package app.familytreeatlas.core.kinship

import app.familytreeatlas.core.kinship.StepKind.CHILD
import app.familytreeatlas.core.kinship.StepKind.PARENT
import app.familytreeatlas.core.kinship.StepKind.SIBLING
import app.familytreeatlas.core.kinship.StepKind.SPOUSE
import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.ParentSide
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.T0
import app.familytreeatlas.core.model.Tree
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.withRecords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The connection between chosen people (SPEC §6). */
class ConnectionTest {
    private var tree = TreeFile(tree = Tree("t", "Test"))
    private val editor get() = TreeEditor(tree, contributor = "me", now = { T0 })
    private val index get() = TreeIndex(tree)

    private fun apply(records: List<Record>) { tree = tree.withRecords(records) }
    private fun add(given: String, sex: Sex = Sex.U): Person = editor.person(given, "Petrović", sex).also { apply(listOf(it)) }
    private fun parent(of: Person, given: String, sex: Sex): Person = editor.person(given, "Petrović", sex).also { apply(editor.addParent(of.id, it)) }
    private fun sibling(of: Person, given: String, sex: Sex = Sex.U): Person = editor.person(given, "Petrović", sex).also { apply(editor.addSibling(of.id, it)) }
    private fun spouse(of: Person, given: String, sex: Sex): Person = editor.person(given, "Jovanović", sex).also { apply(editor.addSpouse(of.id, it)) }
    private fun child(of: Person, given: String, sex: Sex = Sex.U): Person = editor.person(given, "Petrović", sex).also { apply(editor.addChild(of.id, it)) }

    private fun find(vararg people: Person) = Connections.find(index, people.map { it.id })

    /** Steps as (next person's name, kind). */
    private fun Connection.path() = steps.map { index.person(it.toId)?.givenNames to it.kind }

    @Test
    fun parentAndChildAreOneStepApart() {
        val me = add("Marko", Sex.M)
        val dad = parent(me, "Petar", Sex.M)

        assertEquals(listOf("Petar" to PARENT), find(me, dad).path())
        assertEquals(listOf("Marko" to CHILD), find(dad, me).path())
        assertEquals(setOf(me.id, dad.id), find(me, dad).personIds)
        assertEquals(setOf(index.birthFamily(me.id)!!.id), find(me, dad).familyIds)
    }

    @Test
    fun siblingsMeetInTheirFamily() {
        val me = add("Marko", Sex.M)
        parent(me, "Petar", Sex.M)
        val sister = sibling(me, "Mara", Sex.F)

        val c = find(me, sister)
        assertEquals(listOf("Mara" to SIBLING), c.path())
        assertEquals(setOf(me.id, sister.id), c.personIds, "the parents are not on the path")
    }

    @Test
    fun siblingsWithoutParentsAreConnected() {
        val me = add("Marko", Sex.M)
        val sister = sibling(me, "Mara", Sex.F)

        assertEquals(listOf("Mara" to SIBLING), find(me, sister).path())
    }

    @Test
    fun firstCousinsGoThroughTheParentsAndAunt() {
        val me = add("Marko", Sex.M)
        val dad = parent(me, "Petar", Sex.M)
        parent(dad, "Jovan", Sex.M)
        val aunt = sibling(dad, "Mara", Sex.F)
        val cousin = child(aunt, "Ana", Sex.F)

        val c = find(me, cousin)
        assertEquals(listOf("Petar" to PARENT, "Mara" to SIBLING, "Ana" to CHILD), c.path())
        assertEquals(setOf(me.id, dad.id, aunt.id, cousin.id), c.personIds)
        assertEquals(c.personIds.size + c.familyIds.size - 1, c.edges.size, "the connection is a tree")
    }

    @Test
    fun inLawsGoThroughTheMarriage() {
        val me = add("Marko", Sex.M)
        val wife = spouse(me, "Jelena", Sex.F)
        val brotherInLaw = sibling(wife, "Nikola", Sex.M)

        assertEquals(listOf("Jelena" to SPOUSE, "Nikola" to SIBLING), find(me, brotherInLaw).path())
    }

    @Test
    fun halfSiblingsGoThroughTheSharedParent() {
        val me = add("Marko", Sex.M)
        parent(me, "Petar", Sex.M)
        parent(me, "Milica", Sex.F)
        val half = editor.person("Jovan", "Petrović", Sex.M).also { apply(editor.addHalfSibling(me.id, it, ParentSide.FATHER)) }

        assertEquals(listOf("Petar" to PARENT, "Jovan" to CHILD), find(me, half).path())
    }

    @Test
    fun severalPeopleAreJoinedByOneTree() {
        val me = add("Marko", Sex.M)
        val dad = parent(me, "Petar", Sex.M)
        val sister = sibling(me, "Mara", Sex.F)
        parent(dad, "Jovan", Sex.M)
        val aunt = sibling(dad, "Vera", Sex.F)
        val cousin = child(aunt, "Ana", Sex.F)

        val c = find(me, sister, cousin)
        assertEquals(setOf(me.id, sister.id, dad.id, aunt.id, cousin.id), c.personIds)
        assertEquals(3, c.familyIds.size)
        assertEquals(c.personIds.size + c.familyIds.size - 1, c.edges.size, "the connection is a tree")
        assertEquals(emptyList(), c.steps, "steps are only shown for two people")
        assertEquals(emptyList(), c.unconnected)
    }

    @Test
    fun peopleWithoutAPathAreUnconnected() {
        val me = add("Marko", Sex.M)
        val dad = parent(me, "Petar", Sex.M)
        val stranger = add("Stevan", Sex.M)

        val two = find(me, stranger)
        assertEquals(listOf(stranger.id), two.unconnected)
        assertEquals(setOf(me.id), two.personIds)
        assertEquals(emptyList(), two.steps)

        // The group with the most chosen people is the one that is shown.
        val three = find(stranger, me, dad)
        assertEquals(listOf(stranger.id), three.unconnected)
        assertEquals(setOf(me.id, dad.id), three.personIds)
        assertEquals(listOf("Petar" to PARENT), three.path())
    }

    @Test
    fun aDeletedPersonBreaksThePath() {
        val me = add("Marko", Sex.M)
        val dad = parent(me, "Petar", Sex.M)
        val grandpa = parent(dad, "Jovan", Sex.M)
        assertEquals(listOf("Petar" to PARENT, "Jovan" to PARENT), find(me, grandpa).path())

        apply(editor.deletePerson(dad.id))
        assertEquals(listOf(grandpa.id), find(me, grandpa).unconnected)
    }

    @Test
    fun kumstvoIsNotAConnection() {
        val me = add("Marko", Sex.M)
        val kum = add("Stevan", Sex.M)
        apply(editor.linkAssociation(me.id, kum.id, AssociationRole.GODPARENT))

        assertEquals(listOf(kum.id), find(me, kum).unconnected)
    }

    @Test
    fun unknownAndRepeatedIdsAreLeftOut() {
        val me = add("Marko", Sex.M)
        val dad = parent(me, "Petar", Sex.M)

        val c = Connections.find(index, listOf("nobody", me.id, me.id, dad.id))
        assertEquals(listOf(me.id, dad.id), c.selected)
        assertEquals(listOf("Petar" to PARENT), c.path())
        assertTrue(Connections.find(index, emptyList()).personIds.isEmpty())
    }
}
