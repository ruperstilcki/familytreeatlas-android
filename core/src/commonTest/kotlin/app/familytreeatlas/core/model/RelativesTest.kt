package app.familytreeatlas.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Brothers, sisters, half-siblings and kumovi (SPEC §5.2). */
class RelativesTest {
    private var tree = TreeFile(tree = Tree("t", "Test"))
    private val editor get() = TreeEditor(tree, contributor = "me", now = { T0 })
    private val index get() = TreeIndex(tree)

    private fun apply(records: List<Record>) { tree = tree.withRecords(records) }

    private fun add(given: String, sex: Sex = Sex.U): Person = editor.person(given, "Petrović", sex).also { apply(listOf(it)) }

    private fun parent(childId: String, given: String, sex: Sex): Person =
        editor.person(given, "Petrović", sex).also { apply(editor.addParent(childId, it)) }

    private fun sibling(personId: String, given: String, sex: Sex = Sex.U): Person =
        editor.person(given, "Petrović", sex).also { apply(editor.addSibling(personId, it)) }

    private fun half(personId: String, given: String, side: ParentSide, familyId: String? = null): Person =
        editor.person(given, "Petrović").also { apply(editor.addHalfSibling(personId, it, side, familyId)) }

    private fun kinds(personId: String) = index.siblings(personId).map { it.person.givenNames to it.kind }

    // ---- Siblings ------------------------------------------------------------------------

    @Test
    fun siblingJoinsTheBirthFamily() {
        val me = add("Ana", Sex.F)
        val dad = parent(me.id, "Milan", Sex.M)
        val mom = parent(me.id, "Jelena", Sex.F)
        val brother = sibling(me.id, "Marko", Sex.M)

        assertEquals(dad to mom, index.parents(brother.id))
        assertEquals(listOf("Marko" to SiblingKind.FULL), kinds(me.id))
        assertEquals(listOf("Ana" to SiblingKind.FULL), kinds(brother.id))
        assertEquals(1, tree.families.size)
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun siblingsWithoutParentsShareTheParentsAddedLater() {
        val me = add("Ana", Sex.F)
        val sister = sibling(me.id, "Mila", Sex.F)
        val family = tree.families.single()
        assertEquals(null to null, family.partner1Id to family.partner2Id)
        assertEquals(emptyList(), validate(tree))

        val dad = parent(sister.id, "Milan", Sex.M)
        assertEquals(dad to null, index.parents(me.id), "a parent added to one is the parent of both")
        assertEquals(listOf("Mila" to SiblingKind.FULL), kinds(me.id))
        assertEquals(1, tree.families.size)
    }

    @Test
    fun halfSiblingOnTheFatherSideGetsANewFamilyOfTheFather() {
        val me = add("Ana", Sex.F)
        val dad = parent(me.id, "Milan", Sex.M)
        val mom = parent(me.id, "Jelena", Sex.F)
        val half = half(me.id, "Marko", ParentSide.FATHER)

        assertEquals(dad to null, index.parents(half.id), "the other parent is unknown")
        assertEquals(2, index.familiesAsPartner(dad.id).size)
        assertEquals(1, index.familiesAsPartner(mom.id).size)
        assertEquals(listOf("Marko" to SiblingKind.HALF_FATHER), kinds(me.id))
        assertEquals(listOf("Ana" to SiblingKind.HALF_FATHER), kinds(half.id))
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun halfSiblingOnTheMotherSideCanJoinHerOtherMarriage() {
        val me = add("Ana", Sex.F)
        parent(me.id, "Milan", Sex.M)
        val mom = parent(me.id, "Jelena", Sex.F)
        val second = editor.person("Zoran", sex = Sex.M).also { apply(editor.addSpouse(mom.id, it)) }
        val secondFamily = index.familiesAsPartner(mom.id).single { second.id in listOf(it.partner1Id, it.partner2Id) }

        val half = half(me.id, "Nina", ParentSide.MOTHER, secondFamily.id)
        assertEquals(second to mom, index.parents(half.id))
        assertEquals(listOf("Nina" to SiblingKind.HALF_MOTHER), kinds(me.id))
        assertEquals(emptyList(), validate(tree))

        // The person's own family is not "another" family.
        val own = index.birthFamily(me.id)!!
        assertFailsWith<IllegalArgumentException> { editor.addHalfSibling(me.id, editor.person("X"), ParentSide.MOTHER, own.id) }
    }

    @Test
    fun halfSiblingWithoutThatParentMakesOneWithoutAName() {
        val me = add("Ana", Sex.F)
        val mom = parent(me.id, "Jelena", Sex.F)
        val half = half(me.id, "Marko", ParentSide.FATHER)

        val dad = index.parents(me.id).first!!
        assertEquals(null to Sex.M, dad.fullName to dad.sex)
        assertEquals(mom, index.parents(me.id).second, "the father joins the existing family")
        assertEquals(dad to null, index.parents(half.id))
        assertEquals(listOf("Marko" to SiblingKind.HALF_FATHER), kinds(me.id))
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun halfSiblingOfAPersonWithoutParents() {
        val me = add("Ana", Sex.F)
        half(me.id, "Nina", ParentSide.MOTHER)
        val mom = index.parents(me.id).second!!
        assertEquals(Sex.F, mom.sex)
        assertEquals(listOf("Nina" to SiblingKind.HALF_MOTHER), kinds(me.id))
        assertEquals(2, index.familiesAsPartner(mom.id).size)
        assertEquals(emptyList(), validate(tree))
    }

    @Test
    fun halfSiblingIsRefusedWhenNoParentCanBeOnThatSide() {
        val me = add("Ana")
        parent(me.id, "Jelena", Sex.F)
        parent(me.id, "Vesna", Sex.F)
        assertFailsWith<IllegalStateException> { editor.addHalfSibling(me.id, editor.person("X"), ParentSide.FATHER) }
    }

    @Test
    fun siblingsAreOldestFirstAndTheSameCoupleMeansFull() {
        val me = add("Ana", Sex.F)
        val dad = parent(me.id, "Milan", Sex.M)
        val mom = parent(me.id, "Jelena", Sex.F)
        val older = sibling(me.id, "Stariji", Sex.M)
        apply(listOf(editor.event(older.id, EventType.BIRTH, GenDate(year = 1980))))
        apply(listOf(editor.event(me.id, EventType.BIRTH, GenDate(year = 1985))))
        // An imported file can have the same couple twice: their children are still full siblings.
        val again = Family(id = "again", createdAt = T0, updatedAt = T0, partner1Id = dad.id, partner2Id = mom.id)
        val twin = add("Duplikat")
        apply(listOf(again, child("l", again.id, twin.id)))
        val younger = sibling(me.id, "Mlađi", Sex.M)
        apply(listOf(editor.event(younger.id, EventType.BIRTH, GenDate(year = 1990))))

        assertEquals(listOf("Stariji", "Mlađi", "Duplikat"), kinds(me.id).map { it.first })
        assertTrue(kinds(me.id).all { it.second == SiblingKind.FULL })
    }

    // ---- Kumovi --------------------------------------------------------------------------

    @Test
    fun kumoviOfAPersonAndOfACouple() {
        val me = add("Ana", Sex.F)
        val kum = add("Stevan", Sex.M)
        apply(editor.linkAssociation(me.id, kum.id, AssociationRole.GODPARENT))
        apply(editor.linkAssociation(me.id, kum.id, AssociationRole.GODPARENT))
        assertEquals(1, tree.associations.size, "the same tie is not made twice")

        val husband = editor.person("Pera", sex = Sex.M).also { apply(editor.addSpouse(me.id, it)) }
        val couple = index.familiesAsPartner(me.id).single()
        val kuma = editor.person("Mara", sex = Sex.F).also { apply(editor.addAssociation(couple.id, it, AssociationRole.WEDDING_WITNESS)) }

        assertEquals(listOf(kum.id), index.associations(me.id).map { it.associateId })
        assertEquals(listOf(kuma.id), index.associations(couple.id).map { it.associateId })
        assertEquals(listOf(me.id), index.associationsOf(kum.id).map { it.ownerId })
        assertEquals(emptyList(), validate(tree))

        assertFailsWith<IllegalArgumentException> { editor.linkAssociation(me.id, me.id, AssociationRole.GODPARENT) }
        assertFailsWith<IllegalArgumentException> { editor.linkAssociation(couple.id, husband.id, AssociationRole.WEDDING_WITNESS) }
        assertFailsWith<IllegalArgumentException> { editor.linkAssociation(couple.id, kum.id, AssociationRole.GODPARENT) }
        assertFailsWith<IllegalArgumentException> { editor.linkAssociation(me.id, kum.id, AssociationRole.WEDDING_WITNESS) }
    }

    @Test
    fun deletingAPersonDeletesTheirKumstva() {
        val me = add("Ana", Sex.F)
        val kum = add("Stevan", Sex.M)
        val godchild = add("Luka", Sex.M)
        apply(editor.linkAssociation(me.id, kum.id, AssociationRole.GODPARENT))
        apply(editor.linkAssociation(godchild.id, me.id, AssociationRole.GODPARENT))
        val husband = editor.person("Pera", sex = Sex.M).also { apply(editor.addSpouse(me.id, it)) }
        val couple = index.familiesAsPartner(me.id).single()
        apply(editor.linkAssociation(couple.id, kum.id, AssociationRole.WEDDING_WITNESS))

        apply(editor.deletePerson(me.id))
        assertTrue(tree.associations.all { it.deleted }, "as godchild, as kum, and of the childless couple that is gone")
        assertEquals(emptyList(), index.associationsOf(kum.id))
        assertEquals(emptyList(), index.familiesAsPartner(husband.id))
        assertEquals(emptyList(), validate(tree))
    }
}
