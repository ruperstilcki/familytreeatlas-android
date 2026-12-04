package app.familytreeatlas.core.merge

import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.Family
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.MergeMemory
import app.familytreeatlas.core.model.Note
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.newId
import app.familytreeatlas.core.model.nowTimestamp
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.core.text.normalizeName
import app.familytreeatlas.core.text.phoneticKey
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Why two persons are taken as one. */
enum class MatchReason {
    /** Same record ID: the trees share an origin (SPEC §9.1). */
    SAME_ID,

    /** Linked by an earlier merge, or the same GEDCOM `_UID`. */
    REMEMBERED,

    /** Decided by the user in this merge. */
    USER,
}

/** A possible "same person" pair for the user to decide. [relatives] counts matched relatives. */
data class Suggestion(val theirId: String, val myId: String, val score: Int, val relatives: Int)

/** What to keep where two records of the same person differ (SPEC §9.3). */
enum class Choice { MINE, THEIRS, BOTH }

enum class PersonField { GIVEN_NAMES, SURNAME, BIRTH_SURNAME, NICKNAME, SEX }

sealed interface Difference {
    /** Stable key for remembering the user's choice. */
    val key: String
    val default: Choice
    val canKeepBoth: Boolean
}

/** A name field or the sex differs (or only their tree has it). */
data class FieldDifference(val field: PersonField, val mine: String?, val theirs: String, override val default: Choice) : Difference {
    override val key get() = field.name
    override val canKeepBoth get() = false
}

/**
 * Birth, baptism, death or burial differs (or only their tree has it). [Choice.BOTH] keeps theirs
 * as an alternative event, e.g. born 1890 (mine) / 1891 (theirs).
 */
data class EventDifference(val type: EventType, val mine: Event?, val theirs: Event, override val default: Choice) : Difference {
    override val key get() = "EVENT:${type.name}"
    override val canKeepBoth get() = mine != null
}

data class MergeReport(
    val personsAdded: Int = 0,
    val personsMerged: Int = 0,
    val eventsAdded: Int = 0,
    val familiesAdded: Int = 0,
    val linksAdded: Int = 0,
    val notesAdded: Int = 0,
    val associationsAdded: Int = 0,
    val mediaAdded: Int = 0,
    /** Their records that this tree has deleted: the deletion stands. */
    val keptDeleted: Int = 0,
)

/** Records to save, the updated memory and kept GEDCOM, and new consistency warnings. */
data class MergeResult(
    val records: List<Record>,
    val memory: MergeMemory,
    val gedcomRecords: List<String>,
    val report: MergeReport,
    val warnings: List<ConsistencyWarning>,
)

/**
 * Merging [theirs] (a file someone sent) into [mine] (SPEC §9). Same-ID records and persons
 * remembered from earlier merges are matched at once; everyone else gets [suggestions] for the
 * user to decide. Nothing is merged without the user: [accept], [reject] or [skip] each pair,
 * pick [Choice]s for differences, then [apply]. New records keep their IDs and their
 * contributor, so the next file from the same tree only brings what is new.
 */
class MergeSession(
    val mine: TreeFile,
    val theirs: TreeFile,
    private val contributor: String?,
    private val now: () -> String = ::nowTimestamp,
) {
    val my = TreeIndex(mine)
    val their = TreeIndex(theirs)
    private val memory = mine.mergeMemory ?: MergeMemory()

    /** Their living persons in file order, except those this tree has deleted. */
    val theirPersons: List<Person>
    private val deletedHere: Set<String> = mine.records.filter { it.deleted }.mapTo(HashSet()) { it.id }

    private val matched = LinkedHashMap<String, String>()
    private val reasons = HashMap<String, MatchReason>()
    private val taken = HashMap<String, String>() // my person -> their person
    private val rejected = HashSet<String>(memory.notSame)
    private val newRejections = LinkedHashSet<String>()
    private val skipped = LinkedHashSet<String>()
    private val choices = HashMap<String, Choice>()

    init {
        theirPersons = theirs.persons.filter { it.id in their.persons && it.id !in deletedHere }
        val absorbed = HashMap<String, String>()
        for (p in my.persons.values) p.mergedFrom.forEach { absorbed[it] = p.id }
        for (t in theirPersons) {
            val myId = when {
                t.id in my.persons -> t.id
                else -> keys(t).firstNotNullOfOrNull { k -> memory.identities[k]?.takeIf { it in my.persons } } ?: absorbed[t.id]
            } ?: continue
            if (myId !in taken) link(t.id, myId, if (myId == t.id) MatchReason.SAME_ID else MatchReason.REMEMBERED)
        }
    }

    val matches: Map<String, String> get() = matched
    fun reason(theirId: String): MatchReason? = reasons[theirId]
    val unmatched: List<Person> get() = theirPersons.filter { it.id !in matched }

    /** Pairs to decide, most certain first (those next to already matched relatives lead). */
    fun suggestions(): List<Suggestion> {
        val best = unmatched.mapNotNull { best(it) }
            .groupBy { it.myId }.map { (_, list) -> list.maxBy { it.score } }
        val order = compareByDescending<Suggestion> { it.theirId !in skipped }
            .thenByDescending { it.relatives > 0 }.thenByDescending { it.score }
        return best.sortedWith(order)
    }

    fun accept(theirId: String, myId: String) {
        taken[myId]?.let { unlink(it) }
        link(theirId, myId, MatchReason.USER)
        skipped -= theirId
    }

    fun reject(theirId: String, myId: String) {
        val t = their.person(theirId) ?: return
        keys(t).forEach { k -> "$k|$myId".let { rejected += it; newRejections += it } }
        skipped -= theirId
    }

    /** Decide later: the pair moves to the end; undecided persons are added as new. */
    fun skip(theirId: String) { skipped += theirId }

    fun unlink(theirId: String) {
        matched.remove(theirId)?.let { taken.remove(it) }
        reasons.remove(theirId)
    }

    private fun link(theirId: String, myId: String, reason: MatchReason) {
        matched[theirId] = myId
        reasons[theirId] = reason
        taken[myId] = theirId
    }

    /** Keys a person of theirs is remembered by: the ID, and GEDCOM `_UID`/`UID`. */
    fun keys(t: Person): List<String> = listOf(t.id) + t.gedcom?.extras.orEmpty()
        .filter { it.under.isEmpty() }
        .mapNotNull { UID.find(it.lines)?.groupValues?.get(1) }
        .map { "uid:$it" }

    // ---- Scoring ------------------------------------------------------------------------

    private class Facts(val birth: Int?, val death: Int?, val place: String?)

    private val myFacts = HashMap<String, Facts>()
    private val theirFacts = HashMap<String, Facts>()

    private fun facts(index: TreeIndex, id: String, cache: HashMap<String, Facts>) = cache.getOrPut(id) {
        val b = index.birth(id)
        Facts(
            birth = b?.date?.let { it.year ?: it.endYear },
            death = index.death(id)?.date?.let { it.year ?: it.endYear },
            place = b?.placeId?.let { index.places[it]?.name }?.let(::normalizeName),
        )
    }

    private fun surnameKeys(p: Person): Set<String> =
        listOfNotNull(p.surname, p.birthSurname).map(::phoneticKey).filter { it.isNotEmpty() }.toSet().ifEmpty { setOf("") }

    private val mySurnames: Map<String, List<Person>> = buildMap<String, MutableList<Person>> {
        for (p in my.persons.values) surnameKeys(p).forEach { getOrPut(it) { mutableListOf() } += p }
    }

    private class Relatives(val parents: Set<String>, val spouses: Set<String>, val children: Set<String>)

    private val myRelatives = HashMap<String, Relatives>()
    private val theirRelatives = HashMap<String, Relatives>()

    private fun relatives(index: TreeIndex, id: String, cache: HashMap<String, Relatives>) = cache.getOrPut(id) {
        val (a, b) = index.parents(id)
        Relatives(
            parents = setOfNotNull(a?.id, b?.id),
            spouses = index.familiesAsPartner(id).mapNotNullTo(HashSet()) { index.spouse(it, id)?.id },
            children = index.childrenOf(id).mapTo(HashSet()) { it.id },
        )
    }

    /** How many of their person's relatives are matched to the same kind of relative of mine. */
    private fun relativeMatches(t: String, m: String): Int {
        val tr = relatives(their, t, theirRelatives)
        val mr = relatives(my, m, myRelatives)
        fun count(ts: Set<String>, ms: Set<String>) = ts.count { matched[it] in ms }
        return count(tr.parents, mr.parents) + count(tr.spouses, mr.spouses) + count(tr.children, mr.children)
    }

    /** Similarity 0..100 (SPEC §9.2), or null when they cannot be the same person. */
    fun score(theirId: String, myId: String): Int? {
        val t = their.person(theirId) ?: return null
        val m = my.person(myId) ?: return null
        if (t.sex in KNOWN && m.sex in KNOWN && t.sex != m.sex) return null
        val tf = facts(their, t.id, theirFacts)
        val mf = facts(my, m.id, myFacts)
        if (tf.birth != null && mf.birth != null && abs(tf.birth - mf.birth) > 10) return null

        val tg = normalizeName(t.givenNames.orEmpty())
        val mg = normalizeName(m.givenNames.orEmpty())
        val given = when {
            tg.isEmpty() || mg.isEmpty() -> 0.3
            tg == mg -> 1.0
            tg.substringBefore(' ') == mg.substringBefore(' ') -> 0.85
            phoneticKey(tg).substringBefore(' ') == phoneticKey(mg).substringBefore(' ') -> 0.75
            else -> 0.0
        }
        val ts = listOfNotNull(t.surname, t.birthSurname).map(::normalizeName).filter { it.isNotEmpty() }.toSet()
        val ms = listOfNotNull(m.surname, m.birthSurname).map(::normalizeName).filter { it.isNotEmpty() }.toSet()
        val surname = when {
            ts.isEmpty() || ms.isEmpty() -> 0.4
            ts.any { it in ms } -> 1.0
            ts.map(::phoneticKey).any { k -> ms.any { phoneticKey(it) == k } } -> 0.8
            else -> 0.0
        }
        fun years(a: Int?, b: Int?) = when {
            a == null || b == null -> 0.4
            a == b -> 1.0
            abs(a - b) <= 2 -> 0.8
            abs(a - b) <= 5 -> 0.3
            else -> 0.0
        }
        val place = when {
            tf.place == null || mf.place == null -> 0.4
            tf.place == mf.place -> 1.0
            else -> 0.0
        }
        val rel = relativeMatches(t.id, m.id)
        if (given == 0.0 && rel < 2) return null
        val s = 25 * given + 25 * surname + 20 * years(tf.birth, mf.birth) + 5 * years(tf.death, mf.death) + 5 * place + 20 * min(1.0, rel / 2.0)
        return s.roundToInt()
    }

    private fun best(t: Person): Suggestion? {
        val pool = LinkedHashSet<String>()
        surnameKeys(t).forEach { k -> mySurnames[k]?.forEach { pool += it.id } }
        // Walk from matched relatives (SPEC §9.2: from the anchor through the graph).
        val tr = relatives(their, t.id, theirRelatives)
        tr.parents.forEach { p -> matched[p]?.let { pool += relatives(my, it, myRelatives).children } }
        tr.spouses.forEach { s -> matched[s]?.let { pool += relatives(my, it, myRelatives).spouses } }
        tr.children.forEach { c -> matched[c]?.let { pool += relatives(my, it, myRelatives).parents } }

        val tKeys = keys(t)
        return pool.asSequence()
            .filter { it !in taken && tKeys.none { k -> "$k|$it" in rejected } }
            .mapNotNull { m -> score(t.id, m)?.let { Suggestion(t.id, m, it, relativeMatches(t.id, m)) } }
            .filter { it.score >= THRESHOLD || (it.relatives > 0 && it.score >= THRESHOLD_WITH_RELATIVES) }
            .maxByOrNull { it.score }
    }

    // ---- Differences ------------------------------------------------------------------------

    /**
     * What differs between their person and mine: the matched one, or [myId] to preview a
     * suggestion before deciding (nothing in the session changes).
     */
    fun differences(theirId: String, myId: String? = matched[theirId]): List<Difference> {
        if (myId == null) return emptyList()
        val t = their.person(theirId) ?: return emptyList()
        val m = my.person(myId) ?: return emptyList()
        val out = mutableListOf<Difference>()
        fun text(field: PersonField, mine: String?, theirs: String?) {
            if (theirs.isNullOrBlank()) return
            when {
                mine.isNullOrBlank() -> out += FieldDifference(field, null, theirs, Choice.THEIRS)
                normalizeName(mine) != normalizeName(theirs) -> out += FieldDifference(field, mine, theirs, Choice.MINE)
            }
        }
        text(PersonField.GIVEN_NAMES, m.givenNames, t.givenNames)
        text(PersonField.SURNAME, m.surname, t.surname)
        text(PersonField.BIRTH_SURNAME, m.birthSurname, t.birthSurname)
        text(PersonField.NICKNAME, m.nickname, t.nickname)
        if (t.sex != Sex.U && t.sex != m.sex) out += FieldDifference(PersonField.SEX, m.sex.name, t.sex.name, if (m.sex == Sex.U) Choice.THEIRS else Choice.MINE)
        for (type in SINGLE_EVENTS) {
            val te = main(their.events(theirId), type) ?: continue
            val me = my.events(myId).firstOrNull { it.id == te.id } ?: main(my.events(myId), type)
            when {
                me == null -> out += EventDifference(type, null, te, Choice.THEIRS)
                !same(me, te) -> out += EventDifference(type, me, te, if (covers(te, me)) Choice.THEIRS else Choice.MINE)
            }
        }
        return out
    }

    fun choose(theirId: String, key: String, choice: Choice) { choices["$theirId|$key"] = choice }
    fun choice(theirId: String, d: Difference): Choice = choices["$theirId|${d.key}"] ?: d.default

    private fun main(events: List<Event>, type: EventType) = events.filter { it.type == type }.let { l -> l.firstOrNull { !it.isAlternative } ?: l.firstOrNull() }

    private fun placeName(index: TreeIndex, id: String?) = id?.let { index.places[it]?.name }?.let(::normalizeName)

    /** The same date, whichever calendar each is written in (6 May 1912 Julian is 19 May 1912), whatever the text. */
    private fun sameDate(a: GenDate?, b: GenDate?): Boolean =
        a?.inCalendar(DateCalendar.GREGORIAN)?.copy(text = null) == b?.inCalendar(DateCalendar.GREGORIAN)?.copy(text = null)

    /** Their event `t` and my event `m` say the same thing. */
    private fun same(m: Event, t: Event): Boolean =
        m.type == t.type && m.customType == t.customType && sameDate(m.date, t.date) &&
            placeName(my, m.placeId) == placeName(their, t.placeId) &&
            m.description?.let(::normalizeName) == t.description?.let(::normalizeName)

    /** Their event has everything mine has, and more (e.g. 17 Oct 1944 where mine says 1944). */
    private fun covers(t: Event, m: Event): Boolean =
        (m.date == null || sameDate(m.date, t.date) || refines(t.date, m.date)) &&
            (m.placeId == null || placeName(my, m.placeId) == placeName(their, t.placeId)) &&
            (m.description == null || normalizeName(m.description) == t.description?.let(::normalizeName))

    /** [t] is [m] made more precise: same year and calendar, and the month and day where mine has them. */
    private fun refines(t: app.familytreeatlas.core.model.GenDate?, m: app.familytreeatlas.core.model.GenDate): Boolean =
        t != null && t.qualifier == m.qualifier && t.calendar == m.calendar && !t.hasEnd && !m.hasEnd &&
            t.year != null && t.year == m.year && (m.month == null || m.month == t.month) && (m.day == null || m.day == t.day) &&
            (t.month != null || t.day != null) && t != m

    // ---- Applying -----------------------------------------------------------------------

    fun apply(): MergeResult = Applier().run()

    private inner class Applier {
        val editor = TreeEditor(mine, contributor, now)
        val out = LinkedHashMap<String, Record>()
        val personMap = HashMap<String, String>()
        val familyMap = HashMap<String, String>()
        val eventMap = HashMap<String, String>()
        val placeMap = HashMap<String, String>()
        val mediaMap = HashMap<String, String>()
        val allMyIds: Set<String> = mine.records.mapTo(HashSet()) { it.id }
        var report = MergeReport()

        fun put(r: Record) { out[r.id] = r }
        fun current(id: String): Record? = out[id] ?: mine.records.firstOrNull { it.id == id && !it.deleted }

        /** A new ID if theirs is already used here by another record. */
        fun freshId(id: String) = if (id in allMyIds || id in out) newId() else id

        fun run(): MergeResult {
            report = report.copy(keptDeleted = theirs.records.count { !it.deleted && it.id in deletedHere })
            theirPersons.forEach { personMap[it.id] = matched[it.id] ?: it.id }
            persons()
            personEvents()
            families()
            familyEvents()
            links()
            associations()
            notes()
            media()
            photos()

            val records = out.values.toList()
            val identities = memory.identities.toMutableMap()
            for ((tid, mid) in matched) {
                if (reasons[tid] == MatchReason.SAME_ID) continue
                keys(their.person(tid) ?: continue).forEach { identities[it] = mid }
            }
            // Added persons are remembered by their _UID, so a re-exported file from another program still matches.
            for (t in unmatched) keys(t).drop(1).forEach { identities[it] = t.id }
            val merged = mine.withRecords(records)
            val before = Consistency.check(mine).toSet()
            return MergeResult(
                records = records,
                memory = MergeMemory(identities, (memory.notSame + newRejections).distinct()),
                gedcomRecords = mine.gedcomRecords + theirs.gedcomRecords.filter { it !in mine.gedcomRecords },
                report = report,
                warnings = Consistency.check(merged).filter { it !in before },
            )
        }

        fun persons() {
            for (t in theirPersons) {
                val myId = matched[t.id]
                if (myId == null) {
                    put(t)
                    report = report.copy(personsAdded = report.personsAdded + 1)
                    continue
                }
                val m = my.person(myId) ?: continue
                var u = m
                for (d in differences(t.id)) if (d is FieldDifference && choice(t.id, d) == Choice.THEIRS) u = when (d.field) {
                    PersonField.GIVEN_NAMES -> u.copy(givenNames = d.theirs)
                    PersonField.SURNAME -> u.copy(surname = d.theirs)
                    PersonField.BIRTH_SURNAME -> u.copy(birthSurname = d.theirs)
                    PersonField.NICKNAME -> u.copy(nickname = d.theirs)
                    PersonField.SEX -> u.copy(sex = Sex.valueOf(d.theirs))
                }
                if (t.id != m.id) u = u.copy(mergedFrom = (u.mergedFrom + t.id + t.mergedFrom).distinct())
                if (u != m) put(editor.touch(u))
                report = report.copy(personsMerged = report.personsMerged + 1)
            }
        }

        fun place(theirPlaceId: String?): String? {
            if (theirPlaceId == null) return null
            placeMap[theirPlaceId]?.let { return it }
            val p = their.places[theirPlaceId] ?: return null
            val key = normalizeName(p.name)
            val existing = my.places[p.id] ?: my.places.values.firstOrNull {
                normalizeName(it.name) == key && (it.country == null || p.country == null || normalizeName(it.country) == normalizeName(p.country))
            }
            val id = if (existing != null) {
                if (existing.lat == null && p.lat != null && p.lng != null) put(editor.touch(existing.copy(lat = p.lat, lng = p.lng)))
                existing.id
            } else {
                val added = if (p.id in deletedHere) null else p.copy(id = freshId(p.id))
                added?.also { put(it) }?.id
            }
            id?.let { placeMap[theirPlaceId] = it }
            return id
        }

        fun addEvent(e: Event, ownerId: String, alternative: Boolean = e.isAlternative) {
            val added = e.copy(id = freshId(e.id), ownerId = ownerId, placeId = place(e.placeId), isAlternative = alternative)
            put(added)
            eventMap[e.id] = added.id
            report = report.copy(eventsAdded = report.eventsAdded + 1)
        }

        fun personEvents() {
            val decided = HashSet<String>()
            // Birth, baptism, death and burial of matched persons: the user's choices.
            for ((tid, mid) in matched) {
                for (d in differences(tid)) {
                    if (d !is EventDifference) continue
                    decided += d.theirs.id
                    when (choice(tid, d)) {
                        Choice.MINE -> d.mine?.let { eventMap[d.theirs.id] = it.id }
                        Choice.THEIRS -> if (d.mine == null) addEvent(d.theirs, mid) else {
                            put(editor.touch(d.mine.copy(date = d.theirs.date, placeId = place(d.theirs.placeId) ?: d.mine.placeId, description = d.theirs.description ?: d.mine.description)))
                            eventMap[d.theirs.id] = d.mine.id
                        }
                        Choice.BOTH -> addEvent(d.theirs, mid, alternative = true)
                    }
                }
            }
            for (e in theirs.events) {
                if (e.deleted || e.id in decided || e.id in deletedHere) continue
                val owner = personMap[e.ownerId] ?: continue
                val mineSame = my.events(owner).firstOrNull { it.id == e.id }
                when {
                    mineSame != null -> {
                        eventMap[e.id] = mineSame.id
                        // Same record changed on both sides: the newer version, but never a deletion.
                        if (!same(mineSame, e) && e.updatedAt > mineSame.updatedAt) put(e.copy(placeId = place(e.placeId)))
                    }
                    e.ownerId in matched && my.events(owner).any { same(it, e) } ->
                        eventMap[e.id] = my.events(owner).first { same(it, e) }.id
                    else -> addEvent(e, owner)
                }
            }
        }

        fun families() {
            for (f in theirs.families) {
                if (f.deleted || f.id in deletedHere) continue
                val p1 = f.partner1Id?.let { personMap[it] }
                val p2 = f.partner2Id?.let { personMap[it] }
                val kids = their.childLinks(f.id).mapNotNullTo(HashSet()) { personMap[it.childId] }
                if (p1 == null && p2 == null && kids.isEmpty()) continue
                val target = my.families[f.id] ?: findFamily(setOfNotNull(p1, p2), kids)
                if (target != null) {
                    familyMap[f.id] = target.id
                    var u = (current(target.id) as? Family) ?: target
                    for (p in listOfNotNull(p1, p2)) {
                        if (p == u.partner1Id || p == u.partner2Id) continue
                        u = when {
                            u.partner1Id == null -> u.copy(partner1Id = p)
                            u.partner2Id == null -> u.copy(partner2Id = p)
                            else -> u
                        }
                    }
                    if (u.type == FamilyType.UNKNOWN && f.type != FamilyType.UNKNOWN) u = u.copy(type = f.type)
                    if (u != target) put(editor.touch(u))
                } else {
                    val added = f.copy(id = freshId(f.id), partner1Id = p1, partner2Id = p2)
                    put(added)
                    familyMap[f.id] = added.id
                    report = report.copy(familiesAdded = report.familiesAdded + 1)
                }
            }
        }

        /** My family with the same partners, or a compatible one (a missing partner) sharing a child. */
        fun findFamily(partners: Set<String>, kids: Set<String>): Family? {
            val candidates = partners.flatMap { my.familiesAsPartner(it) } + kids.flatMap { k -> my.parentLinks(k).mapNotNull { my.families[it.familyId] } }
            return candidates.distinctBy { it.id }.firstOrNull { f ->
                val mp = setOfNotNull(f.partner1Id, f.partner2Id)
                when {
                    partners.isNotEmpty() && mp == partners -> true
                    (mp.containsAll(partners) || partners.containsAll(mp)) -> my.childLinks(f.id).any { it.childId in kids }
                    else -> false
                }
            }
        }

        fun familyEvents() {
            for (e in theirs.events) {
                if (e.deleted || e.id in deletedHere) continue
                val owner = familyMap[e.ownerId] ?: continue
                val existing = my.events(owner)
                when {
                    existing.any { it.id == e.id } -> eventMap[e.id] = e.id
                    existing.any { same(it, e) } -> eventMap[e.id] = existing.first { same(it, e) }.id
                    // A different marriage date for the same couple is kept as an alternative (SPEC §9.3, "both").
                    e.type in SINGLE_FAMILY_EVENTS && existing.any { it.type == e.type && !it.isAlternative } -> addEvent(e, owner, alternative = true)
                    else -> addEvent(e, owner)
                }
            }
        }

        fun links() {
            val have = HashSet<Pair<String, String>>()
            mine.familyChildren.filter { !it.deleted }.forEach { have += it.familyId to it.childId }
            for (l in theirs.familyChildren) {
                if (l.deleted || l.id in deletedHere) continue
                val family = familyMap[l.familyId] ?: continue
                val child = personMap[l.childId] ?: continue
                if (!have.add(family to child)) continue
                put(l.copy(id = freshId(l.id), familyId = family, childId = child))
                report = report.copy(linksAdded = report.linksAdded + 1)
            }
        }

        /** Their kumovi, between persons and couples that are now in my tree; the same tie is not added twice. */
        fun associations() {
            val have = HashSet<Triple<String, String, AssociationRole>>()
            mine.associations.filter { !it.deleted }.forEach { have += Triple(it.ownerId, it.associateId, it.role) }
            for (a in theirs.associations) {
                if (a.deleted || a.id in deletedHere) continue
                val owner = (if (a.role == AssociationRole.GODPARENT) personMap[a.ownerId] else familyMap[a.ownerId]) ?: continue
                val kum = personMap[a.associateId] ?: continue
                if (owner == kum || !have.add(Triple(owner, kum, a.role))) continue
                put(a.copy(id = freshId(a.id), ownerId = owner, associateId = kum))
                report = report.copy(associationsAdded = report.associationsAdded + 1)
            }
        }

        fun notes() {
            for (n in theirs.notes) {
                if (n.deleted || n.id in deletedHere) continue
                val owner = personMap[n.ownerId] ?: familyMap[n.ownerId] ?: eventMap[n.ownerId] ?: continue
                // The same text on another date is another note ("moved" in 1937 and in 1950).
                val text = n.text.trim().replace(Regex("\\s+"), " ")
                val date = n.date?.copy(text = null)
                val existing = my.notes(owner) + out.values.filterIsInstance<Note>().filter { it.ownerId == owner }
                if (existing.any { it.text.trim().replace(Regex("\\s+"), " ") == text && it.date?.copy(text = null) == date }) continue
                put(n.copy(id = freshId(n.id), ownerId = owner))
                report = report.copy(notesAdded = report.notesAdded + 1)
            }
        }

        fun media() {
            for (md in theirs.media) {
                if (md.deleted || md.id in deletedHere) continue
                val ids = md.personIds.mapNotNull { personMap[it] }
                val existing = my.media.values.firstOrNull { it.id == md.id || it.sha256 == md.sha256 }
                if (existing != null) {
                    mediaMap[md.id] = existing.id
                    val add = ids.filter { it !in existing.personIds }
                    if (add.isNotEmpty()) put(editor.touch(existing.copy(personIds = existing.personIds + add)))
                } else {
                    val added = md.copy(id = freshId(md.id), personIds = ids)
                    put(added)
                    mediaMap[md.id] = added.id
                    report = report.copy(mediaAdded = report.mediaAdded + 1)
                }
            }
        }

        /** Profile photos: an added person's points to the mapped photo; a merged one gets theirs if it had none. */
        fun photos() {
            for (t in theirPersons) {
                val theirPhoto = t.primaryPhotoId ?: continue
                val target = personMap[t.id] ?: continue
                val p = current(target) as? Person ?: continue
                val mapped = mediaMap[theirPhoto]
                val wanted = if (t.id !in matched) mapped else p.primaryPhotoId ?: mapped
                if (wanted != p.primaryPhotoId) put(if (t.id in matched) editor.touch(p.copy(primaryPhotoId = wanted)) else p.copy(primaryPhotoId = wanted))
            }
        }
    }

    private companion object {
        const val THRESHOLD = 55
        const val THRESHOLD_WITH_RELATIVES = 45
        val KNOWN = setOf(Sex.M, Sex.F)
        val SINGLE_EVENTS = listOf(EventType.BIRTH, EventType.BAPTISM, EventType.DEATH, EventType.BURIAL)
        val SINGLE_FAMILY_EVENTS = setOf(EventType.MARRIAGE, EventType.DIVORCE)
        val UID = Regex("^0 _?UID (\\S+)")
    }
}

/**
 * Undo of a merge (SPEC §9.4): the records to save so the tree is as in [backup] again. Records
 * the merge added get a tombstone and changed ones get their old content back, both as new
 * changes, so a later sync carries the undo too.
 */
fun undoRecords(current: TreeFile, backup: TreeFile, editor: TreeEditor): List<Record> {
    val before = backup.records.associateBy { it.id }
    return current.records.mapNotNull { r ->
        val old = before[r.id]
        when {
            old == null -> if (r.deleted) null else editor.deleted(r)
            old != r -> editor.touch(old)
            else -> null
        }
    }.toList()
}
