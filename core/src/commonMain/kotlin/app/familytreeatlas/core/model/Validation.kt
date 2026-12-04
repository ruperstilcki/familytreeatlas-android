package app.familytreeatlas.core.model

enum class IssueCode {
    /** Two records share an ID. */
    DUPLICATE_ID,

    /** A field points to an ID that does not exist. */
    MISSING_REFERENCE,

    /** A field points to a record of the wrong type (e.g. a partner that is a place). */
    WRONG_REFERENCE_TYPE,

    /** A field points to a deleted record. */
    REFERENCE_TO_DELETED,

    /** The same child is in the same family twice. */
    DUPLICATE_LINK,

    /** A date that cannot be right (e.g. 30 February). */
    INVALID_DATE,

    /** Any other value out of its allowed range. */
    INVALID_VALUE,
}

/** One problem found by [validate]. [field] is the property name, as in `tree.json`. */
data class ValidationIssue(
    val recordId: String,
    val field: String,
    val code: IssueCode,
    val message: String,
)

/**
 * Checks that the tree is structurally sound: unique IDs, references that point to existing
 * records of the right type, valid dates and values.
 *
 * Deleted records are not checked themselves, since a tombstone may point anywhere. Family
 * logic such as "two biological fathers" is a separate consistency check (SPEC §9.4).
 */
fun validate(file: TreeFile): List<ValidationIssue> = Validator(file).run()

private class Validator(private val file: TreeFile) {
    private val issues = mutableListOf<ValidationIssue>()
    private val byId = HashMap<String, Record>()

    fun run(): List<ValidationIssue> {
        for (record in file.records) {
            // Keep the first record with an ID, so references to it are still checked against it.
            if (byId.getOrPut(record.id) { record } !== record) {
                issue(record.id, "id", IssueCode.DUPLICATE_ID, "ID is used by more than one record")
            }
        }

        file.tree.homePersonId?.let { ref(file.tree.id, "homePersonId", it, "person") { r -> r is Person } }

        file.persons.live().forEach { p ->
            p.primaryPhotoId?.let { ref(p.id, "primaryPhotoId", it, "media") { r -> r is Media } }
        }

        file.families.live().forEach { f ->
            f.partner1Id?.let { ref(f.id, "partner1Id", it, "person") { r -> r is Person } }
            f.partner2Id?.let { ref(f.id, "partner2Id", it, "person") { r -> r is Person } }
            if (f.partner1Id != null && f.partner1Id == f.partner2Id) {
                issue(f.id, "partner2Id", IssueCode.INVALID_VALUE, "both partners are the same person")
            }
        }

        val links = HashSet<Pair<String, String>>()
        file.familyChildren.live().forEach { fc ->
            ref(fc.id, "familyId", fc.familyId, "family") { r -> r is Family }
            ref(fc.id, "childId", fc.childId, "person") { r -> r is Person }
            val family = byId[fc.familyId] as? Family
            if (family != null && fc.childId in listOf(family.partner1Id, family.partner2Id)) {
                issue(fc.id, "childId", IssueCode.INVALID_VALUE, "a partner cannot be a child in the same family")
            }
            if (!links.add(fc.familyId to fc.childId)) {
                issue(fc.id, "childId", IssueCode.DUPLICATE_LINK, "child is already in this family")
            }
        }

        file.events.live().forEach { e ->
            when (e.type.owner) {
                EventOwner.PERSON -> ref(e.id, "ownerId", e.ownerId, "person") { r -> r is Person }
                EventOwner.FAMILY -> ref(e.id, "ownerId", e.ownerId, "family") { r -> r is Family }
                EventOwner.ANY -> ref(e.id, "ownerId", e.ownerId, "person or family") { r -> r is Person || r is Family }
            }
            if (e.type == EventType.CUSTOM && e.customType.isNullOrBlank()) {
                issue(e.id, "customType", IssueCode.INVALID_VALUE, "custom event needs a type name")
            }
            e.placeId?.let { ref(e.id, "placeId", it, "place") { r -> r is Place } }
            e.date?.problems()?.forEach { issue(e.id, "date", IssueCode.INVALID_DATE, it) }
        }

        file.places.live().forEach { p ->
            if ((p.lat == null) != (p.lng == null)) {
                issue(p.id, "lat", IssueCode.INVALID_VALUE, "lat and lng must be set together")
            }
            p.lat?.let { if (it !in -90.0..90.0) issue(p.id, "lat", IssueCode.INVALID_VALUE, "lat $it is not -90..90") }
            p.lng?.let { if (it !in -180.0..180.0) issue(p.id, "lng", IssueCode.INVALID_VALUE, "lng $it is not -180..180") }
        }

        file.media.live().forEach { m ->
            if (!SHA256.matches(m.sha256)) {
                issue(m.id, "sha256", IssueCode.INVALID_VALUE, "sha256 must be 64 lowercase hex digits")
            }
            m.width?.let { if (it <= 0) issue(m.id, "width", IssueCode.INVALID_VALUE, "width must be positive") }
            m.height?.let { if (it <= 0) issue(m.id, "height", IssueCode.INVALID_VALUE, "height must be positive") }
            m.personIds.forEach { ref(m.id, "personIds", it, "person") { r -> r is Person } }
        }

        file.notes.live().forEach { n ->
            ref(n.id, "ownerId", n.ownerId, "record") { true }
            n.date?.problems()?.forEach { issue(n.id, "date", IssueCode.INVALID_DATE, it) }
        }

        file.associations.live().forEach { a ->
            when (a.role) {
                AssociationRole.GODPARENT -> ref(a.id, "ownerId", a.ownerId, "person") { r -> r is Person }
                AssociationRole.WEDDING_WITNESS -> ref(a.id, "ownerId", a.ownerId, "family") { r -> r is Family }
            }
            ref(a.id, "associateId", a.associateId, "person") { r -> r is Person }
            val family = byId[a.ownerId] as? Family
            if (a.associateId == a.ownerId || (family != null && a.associateId in listOf(family.partner1Id, family.partner2Id))) {
                issue(a.id, "associateId", IssueCode.INVALID_VALUE, "a person cannot be their own kum")
            }
        }

        return issues
    }

    private fun <T : Record> List<T>.live() = asSequence().filter { !it.deleted }

    private fun ref(from: String, field: String, target: String, expected: String, isRightType: (Record) -> Boolean) {
        val record = byId[target]
        when {
            record == null -> issue(from, field, IssueCode.MISSING_REFERENCE, "$target does not exist")
            !isRightType(record) -> issue(from, field, IssueCode.WRONG_REFERENCE_TYPE, "$target is not a $expected")
            record.deleted -> issue(from, field, IssueCode.REFERENCE_TO_DELETED, "$target is deleted")
        }
    }

    private fun issue(recordId: String, field: String, code: IssueCode, message: String) {
        issues += ValidationIssue(recordId, field, code, message)
    }

    private companion object {
        val SHA256 = Regex("^[0-9a-f]{64}$")
    }
}
