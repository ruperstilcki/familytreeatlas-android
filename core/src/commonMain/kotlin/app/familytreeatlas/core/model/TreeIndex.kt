package app.familytreeatlas.core.model

/**
 * Fast lookups of relatives and attached records in a [TreeFile]. Only live (not deleted)
 * records are indexed. Build a new index after the tree changes.
 */
class TreeIndex(val file: TreeFile) {
    val persons: Map<String, Person> = file.persons.live().associateBy { it.id }
    val families: Map<String, Family> = file.families.live().associateBy { it.id }
    val places: Map<String, Place> = file.places.live().associateBy { it.id }
    val media: Map<String, Media> = file.media.live().associateBy { it.id }

    private val familiesByPartner: Map<String, List<Family>> = buildMap<String, MutableList<Family>> {
        for (f in families.values) {
            listOfNotNull(f.partner1Id, f.partner2Id).distinct().forEach { getOrPut(it) { mutableListOf() } += f }
        }
    }
    private val linksByFamily: Map<String, List<FamilyChild>> =
        file.familyChildren.live().filter { it.familyId in families && it.childId in persons }.groupBy { it.familyId }
    private val linksByChild: Map<String, List<FamilyChild>> =
        linksByFamily.values.flatten().groupBy { it.childId }
    private val eventsByOwner: Map<String, List<Event>> =
        file.events.live().groupBy { it.ownerId }.mapValues { (_, list) -> list.sortedWith(EVENT_ORDER) }
    private val notesByOwner: Map<String, List<Note>> =
        file.notes.live().groupBy { it.ownerId }.mapValues { (_, list) -> list.sortedWith(NOTE_ORDER) }
    private val mediaByPerson: Map<String, List<Media>> = buildMap<String, MutableList<Media>> {
        for (m in media.values) m.personIds.distinct().forEach { getOrPut(it) { mutableListOf() } += m }
    }
    private val liveAssociations: List<Association> =
        file.associations.live().filter { it.associateId in persons && (it.ownerId in persons || it.ownerId in families) }
    private val associationsByOwner: Map<String, List<Association>> = liveAssociations.groupBy { it.ownerId }
    private val associationsByAssociate: Map<String, List<Association>> = liveAssociations.groupBy { it.associateId }

    fun person(id: String?): Person? = id?.let { persons[it] }

    /** Families in which the person is a partner (spouse or parent), oldest marriage first. */
    fun familiesAsPartner(personId: String): List<Family> =
        familiesByPartner[personId].orEmpty().sortedWith(compareBy(nullsLast()) { familySortKey(it) })

    /** Links to the families in which the person is a child. */
    fun parentLinks(personId: String): List<FamilyChild> = linksByChild[personId].orEmpty()

    /** The family the person was born into: the first `BIRTH` link, else the first link. */
    fun birthFamily(personId: String): Family? {
        val links = parentLinks(personId)
        val link = links.firstOrNull { it.pedigree == Pedigree.BIRTH } ?: links.firstOrNull()
        return link?.let { families[it.familyId] }
    }

    /** Parents from the birth family, as (partner1, partner2); either may be null. */
    fun parents(personId: String): Pair<Person?, Person?> {
        val f = birthFamily(personId) ?: return null to null
        return person(f.partner1Id) to person(f.partner2Id)
    }

    /** The father or mother of [personId] from the birth family; see [parentOn]. */
    fun parentOn(personId: String, side: ParentSide): Person? = birthFamily(personId)?.let { parentOn(it, side) }

    /**
     * The father or mother in [family]: the partner of that sex, else the other partner when one
     * is of the opposite sex, else by slot (partner 1 is the father, partner 2 the mother).
     */
    fun parentOn(family: Family, side: ParentSide): Person? {
        val (sex, opposite) = if (side == ParentSide.FATHER) Sex.M to Sex.F else Sex.F to Sex.M
        val partners = listOfNotNull(person(family.partner1Id), person(family.partner2Id)).distinctBy { it.id }
        partners.firstOrNull { it.sex == sex }?.let { return it }
        val other = partners.firstOrNull { it.sex == opposite }
        if (other != null) return partners.firstOrNull { it.id != other.id && it.sex != opposite }
        return person(if (side == ParentSide.FATHER) family.partner1Id else family.partner2Id)
    }

    /**
     * Brothers and sisters, oldest first. Children of the families the person is a child in are
     * full siblings; children of their parents' other families are half-siblings, unless that
     * family has the same two parents.
     */
    fun siblings(personId: String): List<Sibling> {
        val kinds = LinkedHashMap<String, SiblingKind>()
        for (link in parentLinks(personId)) {
            for (l in childLinks(link.familyId)) if (l.childId != personId) kinds.getOrPut(l.childId) { SiblingKind.FULL }
        }
        val birth = birthFamily(personId)
        if (birth != null) {
            val couple = setOfNotNull(birth.partner1Id, birth.partner2Id)
            val father = parentOn(birth, ParentSide.FATHER)?.id
            val mother = parentOn(birth, ParentSide.MOTHER)?.id
            for (parentId in couple) {
                val kind = when (parentId) {
                    father -> SiblingKind.HALF_FATHER
                    mother -> SiblingKind.HALF_MOTHER
                    else -> SiblingKind.HALF
                }
                for (f in familiesAsPartner(parentId)) {
                    if (f.id == birth.id) continue
                    val sameCouple = couple.size == 2 && setOfNotNull(f.partner1Id, f.partner2Id) == couple
                    for (l in childLinks(f.id)) {
                        if (l.childId != personId) kinds.getOrPut(l.childId) { if (sameCouple) SiblingKind.FULL else kind }
                    }
                }
            }
        }
        return kinds.mapNotNull { (id, kind) -> persons[id]?.let { Sibling(it, kind) } }
            .sortedWith(compareBy(nullsLast()) { birthSortKey(it.person.id) })
    }

    /** Kumovi of a person (godparents) or of a couple's family (wedding witnesses). */
    fun associations(ownerId: String): List<Association> = associationsByOwner[ownerId].orEmpty()

    /** Ties in which the person is the kum. */
    fun associationsOf(personId: String): List<Association> = associationsByAssociate[personId].orEmpty()

    /** The other partner of [personId] in [family], if any. */
    fun spouse(family: Family, personId: String): Person? =
        person(if (family.partner1Id == personId) family.partner2Id else family.partner1Id)
            ?.takeIf { it.id != personId }

    fun childLinks(familyId: String): List<FamilyChild> = linksByFamily[familyId].orEmpty()

    /** Children of a family, oldest first (unknown birth dates last, in the order they were added). */
    fun children(familyId: String): List<Person> =
        childLinks(familyId).mapNotNull { persons[it.childId] }.sortedWith(compareBy(nullsLast()) { birthSortKey(it.id) })

    /** Children of a person from all their families. */
    fun childrenOf(personId: String): List<Person> =
        familiesAsPartner(personId).flatMap { children(it.id) }.distinctBy { it.id }

    /** Events of a person or family, in date order (undated last). */
    fun events(ownerId: String): List<Event> = eventsByOwner[ownerId].orEmpty()

    /** Notes of a record: dated ones in date order, then the others in the order they were added. */
    fun notes(ownerId: String): List<Note> = notesByOwner[ownerId].orEmpty()

    /** Photos where the person is tagged, with the primary photo first. */
    fun photos(personId: String): List<Media> {
        val primary = person(personId)?.primaryPhotoId
        return mediaByPerson[personId].orEmpty().sortedByDescending { it.id == primary }
    }

    fun primaryPhoto(personId: String): Media? =
        person(personId)?.primaryPhotoId?.let { media[it] } ?: photos(personId).firstOrNull()

    /** Birth, or baptism when birth is not known. Main facts come before alternatives. */
    fun birth(personId: String): Event? = mainEvent(personId, EventType.BIRTH) ?: mainEvent(personId, EventType.BAPTISM)

    /**
     * Death, or burial when death is not known. None for a person the user marked as living:
     * their death and burial stay stored, but are not shown (SPEC §5.2).
     */
    fun death(personId: String): Event? =
        if (markedLiving(personId)) null else mainEvent(personId, EventType.DEATH) ?: mainEvent(personId, EventType.BURIAL)

    /** Burial: the grave is its place (SPEC §5.2). None for a person marked as living, as [death]. */
    fun burial(personId: String): Event? = if (markedLiving(personId)) null else mainEvent(personId, EventType.BURIAL)

    /** The person's events as shown: without death and burial when the user marked the person as living. */
    fun shownEvents(personId: String): List<Event> =
        if (markedLiving(personId)) events(personId).filter { it.type != EventType.DEATH && it.type != EventType.BURIAL } else events(personId)

    private fun markedLiving(personId: String): Boolean = person(personId)?.living == true

    private fun mainEvent(ownerId: String, type: EventType): Event? =
        events(ownerId).filter { it.type == type }.let { list -> list.firstOrNull { !it.isAlternative } ?: list.firstOrNull() }

    private fun birthSortKey(personId: String): Int? = birth(personId)?.date?.sortKey

    private fun familySortKey(f: Family): Int? =
        events(f.id).firstOrNull { it.type == EventType.MARRIAGE }?.date?.sortKey

    fun isLiving(personId: String, currentYear: Int): Boolean =
        person(personId)?.let { isLiving(it, events(personId), currentYear) } ?: false

    private companion object {
        fun <T : Record> List<T>.live() = filter { !it.deleted }

        val EVENT_ORDER: Comparator<Event> = compareBy<Event, Int?>(nullsLast()) { it.date?.sortKey }
            .thenBy { it.type.ordinal }
            .thenBy { it.isAlternative }

        val NOTE_ORDER: Comparator<Note> = compareBy(nullsLast()) { it.date?.sortKey }
    }
}

enum class SiblingKind {
    /** Same parents (brat, sestra). */
    FULL,

    /** Same father only (po ocu). */
    HALF_FATHER,

    /** Same mother only (po majci). */
    HALF_MOTHER,

    /** One shared parent whose side is not known. */
    HALF,
}

data class Sibling(val person: Person, val kind: SiblingKind)

/** "Given Surname", or null when the person has no name at all. */
val Person.fullName: String?
    get() = listOfNotNull(givenNames?.trim(), surname?.trim()).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }
