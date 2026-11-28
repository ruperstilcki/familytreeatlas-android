package app.familytreeatlas.core.sample

import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.DateQualifier
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.Tree
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.withRecords
import kotlin.random.Random

/**
 * Made-up but realistic family trees for tests and demos: founder couples around 1800, children
 * 20-35 years after their parents, spouses from outside, Serbian names and places, the Julian
 * calendar before 1919. The same [seed] always gives the same people (IDs differ).
 */
object SampleTrees {
    private val MALE = listOf("Milan", "Petar", "Jovan", "Nikola", "Đorđe", "Marko", "Stefan", "Dragan", "Milutin", "Radomir", "Živko", "Branko", "Dušan", "Lazar", "Sava")
    private val FEMALE = listOf("Jelena", "Milica", "Ana", "Mara", "Stana", "Ljubica", "Desanka", "Vesna", "Jovanka", "Ruža", "Danica", "Zorka", "Olga", "Kosara", "Smilja")
    private val SURNAMES = listOf("Petrović", "Jovanović", "Nikolić", "Marković", "Đurić", "Stojanović", "Ilić", "Pavlović", "Popović", "Živković", "Lazić", "Savić", "Kostić", "Milošević", "Ristić")
    private val PLACES = listOf("Kragujevac", "Topola", "Valjevo", "Čačak", "Šabac", "Niš", "Kruševac", "Užice", "Smederevo", "Jagodina")

    fun generate(persons: Int, seed: Int = 1, currentYear: Int = 2026, name: String = "Sample"): TreeFile {
        val random = Random(seed)
        var tree = TreeFile(tree = Tree("sample-$seed", name))
        val editor = { TreeEditor(tree, "sample", now = { "2026-01-01T00:00:00.000Z" }) }
        val places = PLACES.map { editor().place(it).copy(country = "Srbija") }
        tree = tree.withRecords(places)

        fun date(year: Int, exact: Boolean): GenDate {
            val calendar = if (year < 1919) DateCalendar.JULIAN else DateCalendar.GREGORIAN
            return if (exact) GenDate(year = year, month = random.nextInt(1, 13), day = random.nextInt(1, 29), calendar = calendar)
            else GenDate(DateQualifier.ABOUT, year, calendar = calendar)
        }

        fun born(p: Person, year: Int): List<Record> {
            val out = mutableListOf<Record>(editor().event(p.id, EventType.BIRTH, date(year, random.nextInt(3) > 0), places.random(random).id))
            val death = year + random.nextInt(30, 90)
            if (death < currentYear) out += editor().event(p.id, EventType.DEATH, date(death, random.nextBoolean()), places.random(random).id)
            return out
        }

        fun newPerson(sex: Sex, surname: String) =
            editor().person(if (sex == Sex.M) MALE.random(random) else FEMALE.random(random), surname, sex)

        // Generation queue: (person, birth year)
        val queue = ArrayDeque<Pair<Person, Int>>()
        var count = 0
        val founders = (persons / 60).coerceIn(1, 8)
        repeat(founders) {
            val surname = SURNAMES.random(random)
            val husband = newPerson(Sex.M, surname)
            val wife = newPerson(Sex.F, surname).copy(birthSurname = SURNAMES.random(random))
            val year = 1790 + random.nextInt(20)
            tree = tree.withRecords(listOf(husband) + born(husband, year))
            tree = tree.withRecords(editor().addSpouse(husband.id, wife) + born(wife, year + random.nextInt(-5, 3)))
            count += 2
            queue.addLast(husband to year)
        }
        while (count < persons && queue.isNotEmpty()) {
            val (parent, year) = queue.removeFirst()
            val family = tree.families.firstOrNull { it.partner1Id == parent.id || it.partner2Id == parent.id } ?: continue
            val surname = parent.surname ?: SURNAMES.random(random)
            var childYear = year + random.nextInt(20, 30)
            repeat(random.nextInt(1, 5)) {
                if (count >= persons || childYear > currentYear - 1) return@repeat
                val sex = if (random.nextBoolean()) Sex.M else Sex.F
                val child = newPerson(sex, surname)
                tree = tree.withRecords(editor().addChild(parent.id, child, family.id) + born(child, childYear))
                count++
                // Most marry someone from another family and have children of their own.
                if (random.nextInt(10) < 7 && count < persons && childYear < currentYear - 25) {
                    val spouse = newPerson(if (sex == Sex.M) Sex.F else Sex.M, if (sex == Sex.M) surname else SURNAMES.random(random))
                    val spouseRecords = editor().addSpouse(child.id, spouse)
                    tree = tree.withRecords(spouseRecords + born(spouse, childYear + random.nextInt(-4, 4)))
                    val marriage = tree.families.last()
                    tree = tree.withRecords(listOf(editor().touch(marriage.copy(type = FamilyType.MARRIED)), editor().event(marriage.id, EventType.MARRIAGE, date(childYear + random.nextInt(19, 28), false))))
                    count++
                    queue.addLast(child to childYear)
                }
                childYear += random.nextInt(2, 6)
            }
        }
        return tree.copy(tree = tree.tree.copy(homePersonId = tree.persons.last { it.id !in tree.families.mapNotNull { f -> f.partner1Id } }.id))
    }

    /** Places used by [generate] (for tests that look one up). */
    val placeNames: List<String> get() = PLACES
}
