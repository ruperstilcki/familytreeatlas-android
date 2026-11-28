package app.familytreeatlas.core.merge

import app.familytreeatlas.core.gedcom.GedcomExport
import app.familytreeatlas.core.gedcom.GedcomImport
import app.familytreeatlas.core.gedcom.GedcomLines
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.validate
import app.familytreeatlas.core.model.withRecords
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * ROADMAP phase 6 "done when": two independently made trees with 20 persons in common merge
 * without duplicates, and a second send of the same tree brings only what is new.
 * spec/fixtures/merge/independent; the right answers are the _TEST_SAME tags in b.ged.
 */
class MergeScenarioTest {
    private val dir = File("../spec/fixtures/merge/independent")
    private val now = "2026-11-28T10:00:00.000Z"

    private fun load(name: String, who: String) = GedcomImport.import(File(dir, name).readText(), name, contributor = who, now = now).tree

    /** b person ID -> a person ID, from the _TEST_SAME tags. */
    private fun truth(a: TreeFile, b: TreeFile): Map<String, String> {
        val byXref = a.persons.associateBy { it.gedcom?.xref }
        return b.persons.mapNotNull { p ->
            val line = p.gedcom?.extras?.firstOrNull { it.lines.startsWith("0 _TEST_SAME") }?.lines ?: return@mapNotNull null
            val xref = GedcomLines.parse(line).records.single().pointer
            p.id to byXref.getValue(xref).id
        }.toMap()
    }

    /** A user who decides every suggestion correctly. Returns the merged tree and how many wrong suggestions were shown. */
    private fun merge(a: TreeFile, b: TreeFile, truth: Map<String, String>): Triple<TreeFile, MergeResult, Int> {
        val s = MergeSession(a, b, "A", now = { now })
        var wrong = 0
        var rounds = 0
        while (true) {
            val next = s.suggestions().firstOrNull() ?: break
            if (truth[next.theirId] == next.myId) s.accept(next.theirId, next.myId) else { s.reject(next.theirId, next.myId); wrong++ }
            if (++rounds > 500) fail("too many suggestions")
        }
        assertEquals(truth.filterKeys { it in b.persons.map { p -> p.id } }, s.matches.filterKeys { it in truth }, "every person in common is found")
        val r = s.apply()
        return Triple(a.withRecords(r.records).copy(mergeMemory = r.memory, gedcomRecords = r.gedcomRecords), r, wrong)
    }

    @Test
    fun independentTreesMergeWithoutDuplicates() {
        val a = load("a.ged", "A")
        val b = load("b.ged", "B")
        val truth = truth(a, b)
        assertEquals(20, truth.size)
        val (merged, result, wrong) = merge(a, b, truth)
        println("MERGE wrong suggestions shown: $wrong, report: ${result.report}, warnings: ${result.warnings}")

        val index = TreeIndex(merged)
        assertEquals(26 + 32 - 20, index.persons.size, "no duplicates")
        assertEquals(emptyList(), validate(merged))
        assertEquals(emptyList(), result.warnings)
        assertTrue(wrong <= 3, "few wrong suggestions: $wrong")

        fun person(xref: String) = merged.persons.first { it.gedcom?.xref == xref }
        val milan = person("A3")
        assertEquals(1, index.familiesAsPartner(milan.id).size, "Milan and Jelena are still one family")
        assertEquals(3, index.children(index.familiesAsPartner(milan.id).single().id).size)
        // B's knowledge joined A's: Mara's parents, and the husband and children of Ruža.
        val mara = person("A6")
        assertEquals(setOf("Đorđe", "Kosara"), index.parents(mara.id).toList().mapNotNull { it?.givenNames }.toSet())
        val ruza = person("A19")
        assertEquals(listOf("Dušan"), index.familiesAsPartner(ruza.id).mapNotNull { index.spouse(it, ruza.id)?.givenNames })
        // Desanka has no parents in B, but keeps hers from A.
        assertEquals("Jovan", index.parents(person("A7").id).first?.givenNames)
        // Gaps are filled: Desanka's death is only in B.
        assertEquals(1965, index.death(person("A7").id)?.date?.year)
        // Kept: A's Julian/precise data where both had a value.
        assertEquals(1880, index.birth(milan.id)?.date?.year)
        // New records keep B as their author (SPEC §9.4).
        assertEquals("B", merged.persons.first { it.givenNames == "Đorđe" }.contributor)
    }

    @Test
    fun secondSendFromTheAppBringsOnlyNews() {
        val a = load("a.ged", "A")
        val b = load("b.ged", "B")
        val (merged, _, _) = merge(a, b, truth(a, b))

        // B uses Family Tree Atlas too: its tree keeps IDs. B adds three persons and sends again.
        var b2 = b
        val branko = b2.persons.first { it.gedcom?.xref == "B17" }
        val e = { TreeEditor(b2, "B", now = { now }) }
        val grandson = e().person("Luka", "Petrović", Sex.M)
        b2 = b2.withRecords(e().addChild(branko.id, grandson, TreeIndex(b2).familiesAsPartner(branko.id).single().id))
        val wife = e().person("Teodora", "Nikolić", Sex.F)
        b2 = b2.withRecords(e().addSpouse(grandson.id, wife))
        b2 = b2.withRecords(e().addChild(grandson.id, e().person("Vasilije", "Petrović", Sex.M)))
        val sent = GedcomImport.import(GedcomExport.export(b2, "test", now = now), "B", now = now).tree

        val s = MergeSession(merged, sent, "A", now = { now })
        assertEquals(emptyList(), s.suggestions(), "nothing to decide again")
        val r = s.apply()
        assertEquals(3, r.report.personsAdded)
        assertEquals(26 + 32 - 20 + 3, TreeIndex(merged.withRecords(r.records)).persons.size)
    }

    @Test
    fun sameFileFromAnotherProgramAgainChangesNothing() {
        val a = load("a.ged", "A")
        val b = load("b.ged", "B")
        val (merged, _, _) = merge(a, b, truth(a, b))
        // The same b.ged again: new IDs on import, but _UID links every person.
        val again = load("b.ged", "B")
        val s = MergeSession(merged, again, "A", now = { now })
        assertEquals(emptyList(), s.suggestions())
        val r = s.apply()
        assertEquals(MergeReport(personsMerged = 32), r.report.copy(keptDeleted = 0))
    }
}
