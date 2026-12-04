package app.familytreeatlas.core.model

/** Builders for tests: fixed timestamps and short readable IDs. */
internal const val T0 = "2026-11-28T10:15:00.000Z"

internal fun person(id: String, given: String? = null, surname: String? = null, sex: Sex = Sex.U, living: Boolean? = null) =
    Person(id = id, createdAt = T0, updatedAt = T0, givenNames = given, surname = surname, sex = sex, living = living)

internal fun family(id: String, p1: String? = null, p2: String? = null, type: FamilyType = FamilyType.MARRIED) =
    Family(id = id, createdAt = T0, updatedAt = T0, partner1Id = p1, partner2Id = p2, type = type)

internal fun child(id: String, familyId: String, childId: String, pedigree: Pedigree = Pedigree.BIRTH) =
    FamilyChild(id = id, createdAt = T0, updatedAt = T0, familyId = familyId, childId = childId, pedigree = pedigree)

internal fun event(id: String, ownerId: String, type: EventType, date: GenDate? = null, placeId: String? = null) =
    Event(id = id, createdAt = T0, updatedAt = T0, ownerId = ownerId, type = type, date = date, placeId = placeId)

internal fun place(id: String, name: String) = Place(id = id, createdAt = T0, updatedAt = T0, name = name)

internal fun association(id: String, ownerId: String, kumId: String, role: AssociationRole = AssociationRole.GODPARENT) =
    Association(id = id, createdAt = T0, updatedAt = T0, ownerId = ownerId, associateId = kumId, role = role)

/**
 * A small but complete tree: Milan and Jelena Petrović, their son Petar, a Julian-calendar
 * birth, a place, a photo and a note. Stevan Marković is their wedding kum and Petar's kršteni
 * kum. It is valid, so tests break one thing at a time.
 */
internal fun sampleTree(): TreeFile = TreeFile(
    tree = Tree(id = "tree", name = "Petrovići", homePersonId = "milan"),
    contributors = listOf(Contributor(id = "user-a", displayName = "Aleksandar")),
    persons = listOf(
        person("milan", "Milan", "Petrović", Sex.M).copy(contributor = "user-a", primaryPhotoId = "photo"),
        person("jelena", "Jelena", "Petrović", Sex.F).copy(birthSurname = "Jovanović"),
        person("petar", "Petar", "Petrović", Sex.M),
        person("stevan", "Stevan", "Marković", Sex.M),
    ),
    families = listOf(family("fam", "milan", "jelena")),
    familyChildren = listOf(child("fc", "fam", "petar")),
    events = listOf(
        event("birth", "milan", EventType.BIRTH, GenDate(DateQualifier.ABOUT, year = 1890, calendar = DateCalendar.JULIAN, text = "ABT @#DJULIAN@ 1890"), "kragujevac"),
        event("marriage", "fam", EventType.MARRIAGE, GenDate(year = 1912, month = 5, day = 6, calendar = DateCalendar.JULIAN)),
        event("job", "milan", EventType.OCCUPATION).copy(description = "kovač"),
    ),
    places = listOf(place("kragujevac", "Kragujevac").copy(country = "Srbija", lat = 44.0128, lng = 20.9114)),
    media = listOf(
        Media(
            id = "photo", createdAt = T0, updatedAt = T0, fileName = "milan.jpg", mimeType = "image/jpeg",
            sha256 = "a".repeat(64), width = 800, height = 600, personIds = listOf("milan"),
        ),
    ),
    notes = listOf(Note(id = "note", createdAt = T0, updatedAt = T0, ownerId = "milan", text = "Iz priče deda-Petra.")),
    associations = listOf(
        association("kum", "petar", "stevan").copy(gedcom = GedcomData(value = "Kum")),
        association("wedding-kum", "fam", "stevan", AssociationRole.WEDDING_WITNESS),
    ),
)
