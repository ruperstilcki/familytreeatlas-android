package app.familytreeatlas.core.model

/**
 * Edits to a tree as pure functions. Each operation returns the records to save, new or changed,
 * with `updatedAt` and `contributor` set; apply them with [TreeFile.withRecords].
 *
 * Nothing is removed: deleting sets the tombstone (SPEC §5.1).
 */
class TreeEditor(
    private val tree: TreeFile,
    private val contributor: String?,
    private val now: () -> String = ::nowTimestamp,
) {
    private val index = TreeIndex(tree)

    // ---- New records ---------------------------------------------------------------------

    fun person(
        givenNames: String? = null,
        surname: String? = null,
        sex: Sex = Sex.U,
        birthSurname: String? = null,
        nickname: String? = null,
    ): Person = now().let { t ->
        Person(
            id = newId(), createdAt = t, updatedAt = t, contributor = contributor,
            givenNames = givenNames.clean(), surname = surname.clean(), sex = sex,
            birthSurname = birthSurname.clean(), nickname = nickname.clean(),
        )
    }

    fun event(
        ownerId: String,
        type: EventType,
        date: GenDate? = null,
        placeId: String? = null,
        description: String? = null,
        customType: String? = null,
    ): Event = now().let { t ->
        Event(
            id = newId(), createdAt = t, updatedAt = t, contributor = contributor, ownerId = ownerId, type = type,
            date = date, placeId = placeId, description = description.clean(), customType = customType.clean(),
        )
    }

    fun place(name: String): Place = now().let { t ->
        Place(id = newId(), createdAt = t, updatedAt = t, contributor = contributor, name = name.trim())
    }

    fun note(ownerId: String, text: String, date: GenDate? = null): Note = now().let { t ->
        Note(id = newId(), createdAt = t, updatedAt = t, contributor = contributor, ownerId = ownerId, text = text.trim(), date = date)
    }

    fun media(fileName: String, mimeType: String, sha256: String, width: Int?, height: Int?, personIds: List<String>): Media =
        now().let { t ->
            Media(
                id = newId(), createdAt = t, updatedAt = t, contributor = contributor, fileName = fileName,
                mimeType = mimeType, sha256 = sha256, width = width, height = height, personIds = personIds,
            )
        }

    private fun family(partner1Id: String?, partner2Id: String?, type: FamilyType): Family = now().let { t ->
        Family(id = newId(), createdAt = t, updatedAt = t, contributor = contributor, partner1Id = partner1Id, partner2Id = partner2Id, type = type)
    }

    private fun childLink(familyId: String, childId: String, pedigree: Pedigree): FamilyChild = now().let { t ->
        FamilyChild(id = newId(), createdAt = t, updatedAt = t, contributor = contributor, familyId = familyId, childId = childId, pedigree = pedigree)
    }

    private fun association(ownerId: String, associateId: String, role: AssociationRole): Association = now().let { t ->
        Association(id = newId(), createdAt = t, updatedAt = t, contributor = contributor, ownerId = ownerId, associateId = associateId, role = role)
    }

    /** Marks a changed record as changed now, by this contributor. */
    @Suppress("UNCHECKED_CAST")
    fun <T : Record> touch(record: T): T {
        val t = now()
        return when (val r = record as Record) {
            is Person -> r.copy(updatedAt = t, contributor = contributor)
            is Family -> r.copy(updatedAt = t, contributor = contributor)
            is FamilyChild -> r.copy(updatedAt = t, contributor = contributor)
            is Event -> r.copy(updatedAt = t, contributor = contributor)
            is Place -> r.copy(updatedAt = t, contributor = contributor)
            is Media -> r.copy(updatedAt = t, contributor = contributor)
            is Note -> r.copy(updatedAt = t, contributor = contributor)
            is Association -> r.copy(updatedAt = t, contributor = contributor)
        } as T
    }

    /** Tombstone for any record. */
    @Suppress("UNCHECKED_CAST")
    fun <T : Record> deleted(record: T): T {
        val r = touch(record) as Record
        return when (r) {
            is Person -> r.copy(deleted = true)
            is Family -> r.copy(deleted = true)
            is FamilyChild -> r.copy(deleted = true)
            is Event -> r.copy(deleted = true)
            is Place -> r.copy(deleted = true)
            is Media -> r.copy(deleted = true)
            is Note -> r.copy(deleted = true)
            is Association -> r.copy(deleted = true)
        } as T
    }

    // ---- Relatives -----------------------------------------------------------------------

    /** Whether [childId] has a free parent slot (no birth family, or one with an empty partner). */
    fun canAddParent(childId: String): Boolean {
        val f = index.birthFamily(childId) ?: return true
        return f.partner1Id == null || f.partner2Id == null
    }

    /**
     * Adds [parent] (a new person from [person]) as a parent of [childId]. The parent goes into the
     * child's birth family if it has a free slot; otherwise a new birth family is made.
     *
     * @throws IllegalStateException if the child already has two parents.
     */
    fun addParent(childId: String, parent: Person): List<Record> {
        val family = index.birthFamily(childId)
        if (family == null) {
            val (p1, p2) = if (parent.sex == Sex.F) null to parent.id else parent.id to null
            val f = family(p1, p2, FamilyType.UNKNOWN)
            return listOf(parent, f, childLink(f.id, childId, Pedigree.BIRTH))
        }
        check(family.partner1Id == null || family.partner2Id == null) { "$childId already has two parents" }
        return listOf(parent, touch(fill(family, parent)))
    }

    /**
     * Adds [spouse] (a new person) as a partner of [personId]. If the person has exactly one
     * family and it has a free partner slot (a single parent), the spouse fills it and so becomes
     * the other parent of those children. Otherwise a new family is made.
     */
    fun addSpouse(personId: String, spouse: Person, type: FamilyType = FamilyType.MARRIED): List<Record> {
        val families = index.familiesAsPartner(personId)
        val single = families.singleOrNull()?.takeIf { it.partner1Id == null || it.partner2Id == null }
        if (single != null) {
            return listOf(spouse, touch(fill(single, spouse).copy(type = if (single.type == FamilyType.UNKNOWN) type else single.type)))
        }
        val person = index.person(personId) ?: error("no person $personId")
        val (p1, p2) = if (person.sex == Sex.F && spouse.sex != Sex.F) spouse.id to personId else personId to spouse.id
        return listOf(spouse, family(p1, p2, type))
    }

    /**
     * Adds [child] (a new person) to a family of [parentId]: [familyId] if given, the only family
     * if there is one, or a new single-parent family if there is none.
     *
     * @throws IllegalArgumentException if the parent has several families and none was chosen.
     */
    fun addChild(parentId: String, child: Person, familyId: String? = null, pedigree: Pedigree = Pedigree.BIRTH): List<Record> {
        val families = index.familiesAsPartner(parentId)
        val family = when {
            familyId != null -> families.firstOrNull { it.id == familyId } ?: throw IllegalArgumentException("$familyId is not a family of $parentId")
            families.size == 1 -> families.single()
            families.isEmpty() -> null
            else -> throw IllegalArgumentException("$parentId has ${families.size} families; choose one")
        }
        if (family != null) return listOf(child, childLink(family.id, child.id, pedigree))
        val parent = index.person(parentId) ?: error("no person $parentId")
        val f = if (parent.sex == Sex.F) family(null, parentId, FamilyType.UNKNOWN) else family(parentId, null, FamilyType.UNKNOWN)
        return listOf(child, f, childLink(f.id, child.id, pedigree))
    }

    /**
     * Adds [sibling] (a new person) as a brother or sister of [personId]: a child of the person's
     * birth family. A person without one gets a family with unknown parents, shared with the
     * sibling, so a parent added later is the parent of both.
     */
    fun addSibling(personId: String, sibling: Person): List<Record> {
        index.person(personId) ?: error("no person $personId")
        val family = index.birthFamily(personId)
        if (family != null) return listOf(sibling, childLink(family.id, sibling.id, Pedigree.BIRTH))
        val f = family(null, null, FamilyType.UNKNOWN)
        return listOf(sibling, f, childLink(f.id, personId, Pedigree.BIRTH), childLink(f.id, sibling.id, Pedigree.BIRTH))
    }

    /**
     * Adds [sibling] (a new person) as a half-sibling of [personId] who shares only the parent on
     * [side]. A person without that parent gets one, without a name. The sibling goes into
     * [familyId], another family of that parent, or else a new family whose other parent is unknown.
     *
     * @throws IllegalStateException if the person has two parents and neither is on [side].
     * @throws IllegalArgumentException if [familyId] is not another family of that parent.
     */
    fun addHalfSibling(personId: String, sibling: Person, side: ParentSide, familyId: String? = null): List<Record> {
        index.person(personId) ?: error("no person $personId")
        val out = mutableListOf<Record>(sibling)
        val parentId = index.parentOn(personId, side)?.id ?: run {
            check(canAddParent(personId)) { "$personId has no parent on side $side and no free parent slot" }
            val parent = person(sex = if (side == ParentSide.FATHER) Sex.M else Sex.F)
            out += addParent(personId, parent)
            parent.id
        }
        if (familyId != null) {
            val family = index.familiesAsPartner(parentId).firstOrNull { it.id == familyId }
                ?: throw IllegalArgumentException("$familyId is not a family of $parentId")
            require(index.parentLinks(personId).none { it.familyId == familyId }) { "$familyId is a family of $personId" }
            out += childLink(family.id, sibling.id, Pedigree.BIRTH)
        } else {
            val f = if (side == ParentSide.FATHER) family(parentId, null, FamilyType.UNKNOWN) else family(null, parentId, FamilyType.UNKNOWN)
            out += f
            out += childLink(f.id, sibling.id, Pedigree.BIRTH)
        }
        return out
    }

    // ---- Kumovi --------------------------------------------------------------------------

    /**
     * Makes [associateId] a kum of [ownerId]: of a person for [AssociationRole.GODPARENT], of a
     * couple's family for [AssociationRole.WEDDING_WITNESS]. Nothing is made when the tie exists.
     *
     * @throws IllegalArgumentException if the owner is not of the right kind, or the kum would be
     *   their own kum.
     */
    fun linkAssociation(ownerId: String, associateId: String, role: AssociationRole): List<Record> {
        when (role) {
            AssociationRole.GODPARENT -> require(index.person(ownerId) != null) { "no person $ownerId" }
            AssociationRole.WEDDING_WITNESS -> {
                val f = index.families[ownerId] ?: throw IllegalArgumentException("no family $ownerId")
                require(associateId != f.partner1Id && associateId != f.partner2Id) { "$associateId is a partner in $ownerId" }
            }
        }
        require(associateId != ownerId) { "$ownerId cannot be their own kum" }
        if (index.associations(ownerId).any { it.associateId == associateId && it.role == role }) return emptyList()
        return listOf(association(ownerId, associateId, role))
    }

    /** Adds [kum] (a new person) as a kum of [ownerId]; see [linkAssociation]. */
    fun addAssociation(ownerId: String, kum: Person, role: AssociationRole): List<Record> =
        listOf(kum) + linkAssociation(ownerId, kum.id, role)

    /** Puts [person] into the free slot of [family], by sex where both are free. */
    private fun fill(family: Family, person: Person): Family = when {
        family.partner1Id == null && family.partner2Id == null ->
            if (person.sex == Sex.F) family.copy(partner2Id = person.id) else family.copy(partner1Id = person.id)
        family.partner1Id == null -> family.copy(partner1Id = person.id)
        else -> family.copy(partner2Id = person.id)
    }

    // ---- Deleting ------------------------------------------------------------------------

    /**
     * Deletes a person and what only makes sense with them: their events, notes, child links and
     * kumstva (as godchild or as kum). They are removed from their families as a partner, and a
     * family left without children is deleted with its events and kumovi. Their parents' family
     * goes too if it is left with no children and at most one partner (a couple stays). Photo tags
     * are removed.
     */
    fun deletePerson(personId: String): List<Record> {
        val person = index.person(personId) ?: return emptyList()
        val out = mutableListOf<Record>(deleted(person))
        index.events(personId).mapTo(out) { deleted(it) }
        index.notes(personId).mapTo(out) { deleted(it) }
        index.associations(personId).mapTo(out) { deleted(it) }
        index.associationsOf(personId).mapTo(out) { deleted(it) }
        for (link in index.parentLinks(personId)) {
            out += deleted(link)
            // A parent family left with no children and at most one partner has no meaning left.
            val f = index.families[link.familyId] ?: continue
            val otherChildren = index.childLinks(f.id).any { it.childId != personId }
            if (!otherChildren && (f.partner1Id == null || f.partner2Id == null)) {
                out += deleted(f)
                index.events(f.id).mapTo(out) { deleted(it) }
                index.notes(f.id).mapTo(out) { deleted(it) }
                index.associations(f.id).mapTo(out) { deleted(it) }
            }
        }

        for (f in index.familiesAsPartner(personId)) {
            val left = f.copy(
                partner1Id = f.partner1Id.takeIf { it != personId },
                partner2Id = f.partner2Id.takeIf { it != personId },
            )
            val hasChildren = index.childLinks(f.id).isNotEmpty()
            if (!hasChildren) {
                out += deleted(left)
                index.events(f.id).mapTo(out) { deleted(it) }
                index.notes(f.id).mapTo(out) { deleted(it) }
                index.associations(f.id).mapTo(out) { deleted(it) }
            } else {
                out += touch(left)
            }
        }
        for (m in index.media.values) {
            if (personId in m.personIds) out += touch(m.copy(personIds = m.personIds - personId))
        }
        return out.distinctBy { it.id }
    }
}

private fun String?.clean(): String? = this?.trim()?.ifEmpty { null }

/**
 * The tree with [records] saved: each replaces the record with the same ID and type, or is
 * appended. Order is kept, so saving does not reshuffle the file.
 */
fun TreeFile.withRecords(records: Iterable<Record>): TreeFile {
    val list = records.toList()
    if (list.isEmpty()) return this
    fun <T : Record> List<T>.upsert(changed: List<T>): List<T> {
        if (changed.isEmpty()) return this
        val byId = changed.associateBy { it.id }
        val replaced = map { byId[it.id] ?: it }
        val existing = mapTo(HashSet()) { it.id }
        return replaced + changed.filter { it.id !in existing }.distinctBy { it.id }
    }
    return copy(
        persons = persons.upsert(list.filterIsInstance<Person>()),
        families = families.upsert(list.filterIsInstance<Family>()),
        familyChildren = familyChildren.upsert(list.filterIsInstance<FamilyChild>()),
        events = events.upsert(list.filterIsInstance<Event>()),
        places = places.upsert(list.filterIsInstance<Place>()),
        media = media.upsert(list.filterIsInstance<Media>()),
        notes = notes.upsert(list.filterIsInstance<Note>()),
        associations = associations.upsert(list.filterIsInstance<Association>()),
    )
}
