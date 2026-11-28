package app.familytreeatlas.core.merge

import app.familytreeatlas.core.model.DateQualifier
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Pedigree
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex

enum class WarningType {
    /** Two different biological fathers (or mothers). */
    TWO_FATHERS, TWO_MOTHERS,

    /** Born before a parent. */
    BORN_BEFORE_PARENT,

    /** A parent younger than 12 at the birth. */
    PARENT_TOO_YOUNG,

    /** Born after the mother died. */
    BORN_AFTER_MOTHER_DIED,

    /** Born more than a year after the father died. */
    BORN_AFTER_FATHER_DIED,

    DEATH_BEFORE_BIRTH,

    /** The person is their own ancestor. */
    OWN_ANCESTOR,
}

/** A likely mistake, about [personId] (and the relative [otherId], if any). */
data class ConsistencyWarning(val type: WarningType, val personId: String, val otherId: String? = null)

/** Consistency checks after a merge (SPEC §9.4). They only warn; nothing is changed. */
object Consistency {
    const val MIN_PARENT_AGE = 12

    fun check(tree: TreeFile): List<ConsistencyWarning> {
        val index = TreeIndex(tree)
        val out = mutableListOf<ConsistencyWarning>()
        for (p in index.persons.values) {
            val birth = year(index.birth(p.id)?.date)
            val death = year(index.death(p.id)?.date)
            if (birth != null && death != null && death < birth) out += ConsistencyWarning(WarningType.DEATH_BEFORE_BIRTH, p.id)

            // Biological parents from every birth link.
            val parents = index.parentLinks(p.id).filter { it.pedigree == Pedigree.BIRTH }
                .mapNotNull { index.families[it.familyId] }
                .flatMap { listOfNotNull(index.person(it.partner1Id), index.person(it.partner2Id)) }
                .distinctBy { it.id }
            parents.filter { it.sex == Sex.M }.takeIf { it.size > 1 }?.let { out += ConsistencyWarning(WarningType.TWO_FATHERS, p.id, it[1].id) }
            parents.filter { it.sex == Sex.F }.takeIf { it.size > 1 }?.let { out += ConsistencyWarning(WarningType.TWO_MOTHERS, p.id, it[1].id) }

            if (birth == null) continue
            for (parent in parents) {
                val pb = year(index.birth(parent.id)?.date)
                val pd = year(index.death(parent.id)?.date)
                when {
                    pb != null && birth < pb -> out += ConsistencyWarning(WarningType.BORN_BEFORE_PARENT, p.id, parent.id)
                    pb != null && birth - pb < MIN_PARENT_AGE -> out += ConsistencyWarning(WarningType.PARENT_TOO_YOUNG, p.id, parent.id)
                }
                if (pd != null && parent.sex == Sex.F && birth > pd) out += ConsistencyWarning(WarningType.BORN_AFTER_MOTHER_DIED, p.id, parent.id)
                if (pd != null && parent.sex == Sex.M && birth > pd + 1) out += ConsistencyWarning(WarningType.BORN_AFTER_FATHER_DIED, p.id, parent.id)
            }
        }
        out += cycles(index)
        return out
    }

    /** A year to compare, only from dates that are about one point in time. */
    private fun year(d: GenDate?): Int? = d?.takeIf {
        it.qualifier in setOf(DateQualifier.EXACT, DateQualifier.ABOUT, DateQualifier.ESTIMATED, DateQualifier.CALCULATED)
    }?.year

    private fun cycles(index: TreeIndex): List<ConsistencyWarning> {
        val state = HashMap<String, Int>() // 1 = on the current path, 2 = done
        val found = LinkedHashSet<String>()
        fun parentsOf(id: String) = index.parentLinks(id).mapNotNull { index.families[it.familyId] }
            .flatMap { listOfNotNull(it.partner1Id, it.partner2Id) }.filter { it in index.persons }
        for (start in index.persons.keys) {
            if (start in state) continue
            // Iterative depth-first search, so very deep (or broken) trees cannot overflow the stack.
            val stack = ArrayDeque<Pair<String, Iterator<String>>>()
            state[start] = 1
            stack.addLast(start to parentsOf(start).iterator())
            while (stack.isNotEmpty()) {
                val (id, parents) = stack.last()
                if (!parents.hasNext()) { state[id] = 2; stack.removeLast(); continue }
                val next = parents.next()
                when (state[next]) {
                    1 -> found += next // back edge: next is its own ancestor
                    null -> { state[next] = 1; stack.addLast(next to parentsOf(next).iterator()) }
                    else -> Unit
                }
            }
        }
        return found.map { ConsistencyWarning(WarningType.OWN_ANCESTOR, it) }
    }
}
