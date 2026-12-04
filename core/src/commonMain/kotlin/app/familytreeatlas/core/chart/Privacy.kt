package app.familytreeatlas.core.chart

import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex

/** "Hide living persons" for exports and sharing (SPEC §8.4). */
object Privacy {
    /**
     * A copy of [tree] in which every living person (by [TreeIndex.isLiving]) is only "[livingName]":
     * no names, dates, places, notes, photos or kept GEDCOM data. Events and notes of their
     * partnerships are removed too, since a marriage date tells about them, and so are kumstva
     * of living persons and of their partnerships. The structure stays,
     * so charts still connect the generations. Deleted records are left out; the stored tree is
     * not changed.
     */
    fun hideLiving(tree: TreeFile, currentYear: Int, livingName: String): TreeFile {
        val index = TreeIndex(tree)
        val living = index.persons.keys.filterTo(HashSet()) { index.isLiving(it, currentYear) }
        if (living.isEmpty()) return withoutTombstones(tree)

        val privateFamilies = index.families.values.filterTo(HashSet()) { it.partner1Id in living || it.partner2Id in living }.mapTo(HashSet()) { it.id }
        val privateOwners = living + privateFamilies
        val events = tree.events.filter { !it.deleted && it.ownerId !in privateOwners }
        val eventIds = events.mapTo(HashSet()) { it.id }
        val keptOwners = index.persons.keys - living + (index.families.keys - privateFamilies) + eventIds
        // A photo showing only living persons goes; one with others loses the living tags.
        val media = tree.media.filter { !it.deleted }.mapNotNull { m ->
            val kept = m.personIds.filter { it !in living }
            if (m.personIds.isNotEmpty() && kept.isEmpty()) null else m.copy(personIds = kept)
        }
        val mediaIds = media.mapTo(HashSet()) { it.id }
        val usedPlaces = events.mapNotNullTo(HashSet()) { it.placeId }

        return tree.copy(
            persons = tree.persons.filter { !it.deleted }.map { p ->
                if (p.id in living) {
                    Person(id = p.id, createdAt = p.createdAt, updatedAt = p.updatedAt, givenNames = livingName, sex = p.sex, living = true)
                } else {
                    p.copy(primaryPhotoId = p.primaryPhotoId?.takeIf { it in mediaIds })
                }
            },
            families = tree.families.filter { !it.deleted }.map { if (it.id in privateFamilies) it.copy(gedcom = null) else it },
            familyChildren = tree.familyChildren.filter { !it.deleted },
            events = events,
            places = tree.places.filter { !it.deleted && it.id in usedPlaces },
            media = media,
            notes = tree.notes.filter { !it.deleted && it.ownerId in keptOwners },
            // A kumstvo tells about both people, so it goes when either side is private.
            associations = tree.associations.filter { !it.deleted && it.ownerId !in privateOwners && it.associateId !in living },
        )
    }

    private fun withoutTombstones(tree: TreeFile) = tree.copy(
        persons = tree.persons.filter { !it.deleted },
        families = tree.families.filter { !it.deleted },
        familyChildren = tree.familyChildren.filter { !it.deleted },
        events = tree.events.filter { !it.deleted },
        places = tree.places.filter { !it.deleted },
        media = tree.media.filter { !it.deleted },
        notes = tree.notes.filter { !it.deleted },
        associations = tree.associations.filter { !it.deleted },
    )
}
