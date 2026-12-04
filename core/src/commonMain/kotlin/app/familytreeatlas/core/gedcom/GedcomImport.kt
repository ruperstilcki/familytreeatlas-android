package app.familytreeatlas.core.gedcom

import app.familytreeatlas.core.date.GedcomDates
import app.familytreeatlas.core.model.Association
import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.Family
import app.familytreeatlas.core.model.FamilyChild
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.GedcomData
import app.familytreeatlas.core.model.GedcomExtra
import app.familytreeatlas.core.model.Media
import app.familytreeatlas.core.model.Note
import app.familytreeatlas.core.model.Pedigree
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.Tree
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.newId
import app.familytreeatlas.core.model.nowTimestamp

/** A media file found for a GEDCOM `FILE` path (inside GEDZIP or `.fta.zip`), already stored. */
data class ResolvedMedia(val sha256: String, val mimeType: String, val width: Int?, val height: Int?)

/** Finds the file for a `FILE` path; a plain `.ged` has none, and its `OBJE` stay as kept GEDCOM. */
fun interface MediaResolver {
    fun resolve(path: String): ResolvedMedia?
}

data class GedcomImportResult(
    val tree: TreeFile,
    /** `HEAD.GEDC.VERS`, e.g. `5.5.1` or `7.0`. */
    val version: String?,
    /** The program that wrote the file (`HEAD.SOUR`). */
    val sourceProgram: String?,
    val warnings: List<String>,
)

/**
 * GEDCOM 5.5.1 and 7.0 import (SPEC §8.1). Mapped data goes into the model; everything else is
 * kept in [GedcomData] and written back on export. Records exported by this app keep their IDs
 * (`_FTA_ID`), so a file sent back and forth keeps its identity for merging (SPEC §9.1).
 */
object GedcomImport {
    fun import(
        text: String,
        treeName: String,
        contributor: String? = null,
        media: MediaResolver? = null,
        now: String = nowTimestamp(),
    ): GedcomImportResult = Importer(GedcomLines.parse(text), treeName, contributor, media, now).run()

    /** Splits a `PLAC` text into place levels: settlement, municipality, district, country. */
    internal fun placeParts(text: String): List<String?> {
        val p = text.split(",").map { it.trim().ifEmpty { null } }
        return when (p.size) {
            1 -> listOf(p[0], null, null, null)
            2 -> listOf(p[0], null, null, p[1])
            3 -> listOf(p[0], null, p[1], p[2])
            4 -> p
            else -> listOf(p[0], p.subList(1, p.size - 2).filterNotNull().joinToString(", ").ifEmpty { null }, p[p.size - 2], p.last())
        }
    }

    /** `Milan /Petrović/` to given names and surname. */
    internal fun nameParts(value: String): Pair<String?, String?> {
        val first = value.indexOf('/')
        if (first < 0) return value.trim().ifEmpty { null } to null
        val second = value.indexOf('/', first + 1).let { if (it < 0) value.length else it }
        val given = (value.substring(0, first) + " " + value.substring(minOf(second + 1, value.length))).trim().replace(Regex("\\s+"), " ")
        return given.ifEmpty { null } to value.substring(first + 1, second).trim().ifEmpty { null }
    }

    /** Whether the original `NAME` text still fits the (possibly edited) names, so export can reuse it. */
    internal fun nameStillValid(value: String, given: String?, surname: String?): Boolean =
        nameParts(value).second == surname && (given == null || given in value)

    internal fun formatName(given: String?, surname: String?): String =
        listOfNotNull(given?.takeIf { it.isNotBlank() }, surname?.let { "/$it/" } ?: "//").joinToString(" ")
}

private class Importer(
    parsed: GedcomLines.Result,
    private val treeName: String,
    private val contributor: String?,
    private val resolver: MediaResolver?,
    private val now: String,
) {
    private val records = parsed.records
    private val warnings = parsed.warnings.toMutableList()
    private val byXref = records.filter { it.xref != null }.associateBy { it.xref!! }

    private val personIds = HashMap<String, String>()
    private val familyIds = HashMap<String, String>()
    private val mediaByXref = HashMap<String, Media>()
    private val usedRecords = HashSet<String>()

    private val persons = mutableListOf<Person>()
    private val families = mutableListOf<Family>()
    private val links = LinkedHashMap<Pair<String, String>, FamilyChild>() // (familyId, childId)
    private val events = mutableListOf<Event>()
    private val places = LinkedHashMap<String, Place>() // by id
    private val placeByText = HashMap<String, String>()
    private val mediaList = mutableListOf<Media>()
    private val notes = mutableListOf<Note>()
    private val associations = mutableListOf<Association>()
    private val primaryPhotoXref = HashMap<String, String>() // personId -> media xref

    fun run(): GedcomImportResult {
        val head = records.firstOrNull { it.tag == "HEAD" }
        val version = head?.child("GEDC")?.valueOf("VERS")
        val program = head?.child("SOUR")?.let { it.valueOf("NAME") ?: it.value }
        val treeTag = head?.child("_FTA_TREE")

        for (r in records) when (r.tag) {
            "INDI" -> r.xref?.let { personIds[it] = r.valueOf("_FTA_ID") ?: newId() }
            "FAM" -> r.xref?.let { familyIds[it] = r.valueOf("_FTA_ID") ?: newId() }
        }
        records.filter { it.tag == "OBJE" && it.xref != null }.forEach { obje -> mediaFromObje(obje)?.let { mediaByXref[obje.xref!!] = it; usedRecords += obje.xref } }

        records.filter { it.tag == "INDI" }.forEach(::person)
        records.filter { it.tag == "FAM" }.forEach(::family)
        records.filter { it.tag == "INDI" }.forEach(::parentLinks)

        // Primary photos are known once media are mapped.
        val mediaIds = mediaByXref.mapValues { it.value.id }
        for (k in persons.indices) {
            val photo = primaryPhotoXref[persons[k].id]?.let { mediaIds[it] } ?: continue
            persons[k] = persons[k].copy(primaryPhotoId = photo)
        }

        val kept = records.filter { r ->
            r.tag !in setOf("HEAD", "TRLR", "INDI", "FAM") && r.xref !in usedRecords && r.valueOf("_FTA_GENERATED") != "Y"
        }.map { GedcomLines.write(listOf(it)).toString().trimEnd() }

        val home = treeTag?.child("_HOME")?.pointer?.let { personIds[it] }
        val tree = TreeFile(
            tree = Tree(id = treeTag?.value?.trim()?.ifEmpty { null } ?: newId(), name = treeTag?.valueOf("NAME") ?: treeName, homePersonId = home),
            persons = persons,
            families = families,
            familyChildren = links.values.toList(),
            events = events,
            places = places.values.toList(),
            media = mediaList,
            notes = notes,
            associations = associations,
            gedcomRecords = kept,
        )
        return GedcomImportResult(tree, version, program, warnings)
    }

    // ---- Persons -------------------------------------------------------------------------

    private fun person(n: GedcomNode) {
        val id = personIds.getValue(n.xref!!)
        val extras = mutableListOf<GedcomExtra>()
        var given: String? = null
        var surname: String? = null
        var nameValue: String? = null
        var birthSurname: String? = null
        var nickname: String? = null
        var sex = Sex.U
        var living: Boolean? = null
        var graveHidden = false
        var nameSeen = false
        val mediaIds = mutableListOf<String>()

        for (c in n.children) when (c.tag) {
            "_FTA_ID", "FAMC", "FAMS" -> Unit // FAMC is read in parentLinks; FAMS follows from FAM
            "NAME" -> when {
                !nameSeen -> {
                    nameSeen = true
                    val (g, s) = GedcomImport.nameParts(c.value.orEmpty())
                    given = c.valueOf("GIVN") ?: g
                    surname = c.valueOf("SURN") ?: s
                    nickname = c.valueOf("NICK")
                    nameValue = c.value?.takeIf { it != GedcomImport.formatName(given, surname) }
                    c.children.filter { it.tag !in setOf("GIVN", "SURN", "NICK") }.forEach { extras += extra("NAME", it) }
                }
                birthSurname == null && c.valueOf("TYPE")?.lowercase() in setOf("birth", "maiden") &&
                    c.children.all { it.tag in setOf("TYPE", "GIVN", "SURN") } ->
                    birthSurname = c.valueOf("SURN") ?: GedcomImport.nameParts(c.value.orEmpty()).second
                else -> extras += extra("", c)
            }
            "SEX" -> sex = when (c.value?.trim()?.uppercase()) { "M" -> Sex.M; "F" -> Sex.F; "X" -> Sex.X; else -> Sex.U }
            "_FTA_LIVING" -> living = c.value?.trim() == "Y"
            "_FTA_GRAVE_HIDDEN" -> graveHidden = c.value?.trim() == "Y"
            "_FTA_PHOTO" -> c.pointer?.let { primaryPhotoXref[id] = it }
            "NOTE", "SNOTE" -> note(id, c)?.let { notes += it } ?: run { extras += extra("", c) }
            "ASSO" -> if (!association(id, c, AssociationRole.GODPARENT)) extras += extra("", c)
            "OBJE" -> {
                val m = c.pointer?.let { mediaByXref[it] } ?: if (c.pointer == null) mediaFromObje(c)?.also { mediaByXref["inline:" + newId()] = it } else null
                if (m != null && c.children.all { it.tag == "_PRIM" }) {
                    mediaIds += m.id
                    if (c.valueOf("_PRIM")?.trim()?.uppercase() == "Y") primaryPhotoXref[id] = mediaByXref.entries.first { it.value.id == m.id }.key
                } else {
                    extras += extra("", c)
                }
            }
            else -> {
                val type = GedcomTags.PERSON_EVENTS[c.tag] ?: if (c.tag in GedcomTags.OTHER_PERSON) EventType.CUSTOM else null
                if (type != null) event(id, c, type, GedcomTags.OTHER_PERSON) else extras += extra("", c)
            }
        }
        persons += Person(
            id = id, createdAt = now, updatedAt = now, contributor = contributor,
            givenNames = given, surname = surname, birthSurname = birthSurname, nickname = nickname,
            sex = sex, living = living, graveHidden = graveHidden,
            gedcom = GedcomData(xref = n.xref, value = nameValue, extras = extras.canonical()),
        )
        mediaIds.forEach { mid -> tagMedia(mid, id) }
    }

    private fun tagMedia(mediaId: String, personId: String) {
        val i = mediaList.indexOfFirst { it.id == mediaId }
        if (i >= 0 && personId !in mediaList[i].personIds) mediaList[i] = mediaList[i].copy(personIds = mediaList[i].personIds + personId)
    }

    /** `INDI.FAMC`: pedigree and kept data of the child links (links themselves come from `FAM.CHIL`). */
    private fun parentLinks(n: GedcomNode) {
        val childId = personIds.getValue(n.xref!!)
        for (famc in n.childrenOf("FAMC")) {
            val familyId = famc.pointer?.let { familyIds[it] }
            if (familyId == null) { warnings += "${n.xref}: FAMC points to a missing family ${famc.value}"; continue }
            val key = familyId to childId
            val link = links[key] ?: link(familyId, childId, famc.valueOf("_FTA_ID"))
            var pedigree = link.pedigree
            val extras = link.gedcom?.extras.orEmpty().toMutableList()
            for (c in famc.children) when (c.tag) {
                "_FTA_ID" -> Unit
                "_FTA_PEDI" -> pedigree = runCatching { Pedigree.valueOf(c.value.orEmpty().trim()) }.getOrDefault(Pedigree.UNKNOWN)
                "PEDI" -> {
                    val mapped = when (c.value?.trim()?.lowercase()) {
                        "birth" -> Pedigree.BIRTH
                        "adopted" -> Pedigree.ADOPTED
                        "foster" -> Pedigree.FOSTER
                        else -> null
                    }
                    if (mapped == null) extras += extra("FAMC", c) else c.children.forEach { extras += extra("FAMC.PEDI", it) }
                    if (famc.child("_FTA_PEDI") == null) pedigree = mapped ?: Pedigree.UNKNOWN
                }
                else -> extras += extra("FAMC", c)
            }
            links[key] = link.copy(
                id = famc.valueOf("_FTA_ID") ?: link.id,
                pedigree = pedigree,
                gedcom = if (extras.isEmpty()) null else GedcomData(extras = extras.canonical()),
            )
        }
    }

    private fun link(familyId: String, childId: String, id: String?): FamilyChild =
        FamilyChild(id = id ?: newId(), createdAt = now, updatedAt = now, contributor = contributor, familyId = familyId, childId = childId)

    // ---- Families ------------------------------------------------------------------------

    private fun family(n: GedcomNode) {
        val id = familyIds.getValue(n.xref!!)
        val extras = mutableListOf<GedcomExtra>()
        var p1: String? = null
        var p2: String? = null
        var type: FamilyType? = null
        for (c in n.children) when (c.tag) {
            "_FTA_ID" -> Unit
            "_FTA_TYPE" -> type = runCatching { FamilyType.valueOf(c.value.orEmpty().trim()) }.getOrNull()
            "HUSB", "WIFE" -> {
                val pid = c.pointer?.let { personIds[it] }
                when {
                    pid == null -> {
                        if (c.pointer != null) warnings += "${n.xref}: ${c.tag} points to a missing person ${c.value}"
                        extras += extra("", c)
                    }
                    c.tag == "HUSB" && p1 == null -> { p1 = pid; c.children.forEach { extras += extra("HUSB", it) } }
                    c.tag == "WIFE" && p2 == null -> { p2 = pid; c.children.forEach { extras += extra("WIFE", it) } }
                    else -> extras += extra("", c)
                }
            }
            "CHIL" -> {
                val childId = c.pointer?.let { personIds[it] }
                if (childId == null) { warnings += "${n.xref}: CHIL points to a missing person ${c.value}"; extras += extra("", c); continue }
                val childNode = byXref[c.pointer]
                val linkId = childNode?.childrenOf("FAMC")?.firstOrNull { it.pointer == n.xref }?.valueOf("_FTA_ID")
                var pedigree = Pedigree.BIRTH
                // Ancestry writes the relation as _FREL/_MREL instead of PEDI; they are also kept as is.
                val rel = (c.valueOf("_FREL") ?: c.valueOf("_MREL"))?.trim()?.lowercase()
                when (rel) {
                    "adopted" -> pedigree = Pedigree.ADOPTED
                    "foster" -> pedigree = Pedigree.FOSTER
                    "step", "stepchild" -> pedigree = Pedigree.STEP
                }
                val linkExtras = c.children.map { extra("CHIL", it) }
                links[id to childId] = link(id, childId, linkId).copy(
                    pedigree = pedigree,
                    gedcom = if (linkExtras.isEmpty()) null else GedcomData(extras = linkExtras.canonical()),
                )
            }
            "NOTE", "SNOTE" -> note(id, c)?.let { notes += it } ?: run { extras += extra("", c) }
            "ASSO" -> if (!association(id, c, AssociationRole.WEDDING_WITNESS)) extras += extra("", c)
            else -> {
                val t = GedcomTags.FAMILY_EVENTS[c.tag] ?: if (c.tag in GedcomTags.OTHER_FAMILY) EventType.CUSTOM else null
                if (t != null) event(id, c, t, GedcomTags.OTHER_FAMILY) else extras += extra("", c)
            }
        }
        val resolvedType = type ?: when {
            n.child("MARR") != null -> FamilyType.MARRIED
            n.child("ENGA") != null -> FamilyType.ENGAGED
            else -> FamilyType.UNKNOWN
        }
        families += Family(
            id = id, createdAt = now, updatedAt = now, contributor = contributor, partner1Id = p1, partner2Id = p2,
            type = resolvedType, gedcom = GedcomData(xref = n.xref, extras = extras.canonical()),
        )
    }

    // ---- Events, places, notes, media ----------------------------------------------------

    private fun event(ownerId: String, n: GedcomNode, type: EventType, otherNames: Map<String, String>) {
        val extras = mutableListOf<GedcomExtra>()
        var date: app.familytreeatlas.core.model.GenDate? = null
        var placeId: String? = null
        var customType: String? = otherNames[n.tag]
        var alternative = false
        val id = n.valueOf("_FTA_ID") ?: newId()
        for (c in n.children) when (c.tag) {
            "_FTA_ID" -> Unit
            "_FTA_ALT" -> alternative = c.value?.trim() == "Y"
            "DATE" -> {
                date = GedcomDates.parse(c.value.orEmpty())
                c.children.forEach { extras += extra("DATE", it) }
            }
            "PLAC" -> placeId = place(c, extras)
            "TYPE" -> if (n.tag == "EVEN" || n.tag == "FACT") customType = c.value?.trim() else extras += extra("", c)
            "NOTE", "SNOTE" -> note(id, c)?.let { notes += it } ?: run { extras += extra("", c) }
            // GEDCOM 7 names the kum on the baptism or the wedding; the model keeps it on the person or couple.
            "ASSO" -> {
                val role = when (type) {
                    EventType.BAPTISM -> AssociationRole.GODPARENT
                    EventType.MARRIAGE -> AssociationRole.WEDDING_WITNESS
                    else -> null
                }
                if (role == null || !association(ownerId, c, role)) extras += extra("", c)
            }
            else -> extras += extra("", c)
        }
        val value = n.value?.trim()?.ifEmpty { null }
        val description = when {
            n.tag in GedcomTags.VALUE_TAGS -> value
            value == null || value.equals("Y", ignoreCase = true) -> null
            else -> value
        }
        val tag = n.tag.takeIf { it == "CHR" || it == "FACT" || it in otherNames }
        events += Event(
            id = id, createdAt = now, updatedAt = now, contributor = contributor, ownerId = ownerId, type = type,
            customType = if (type == EventType.CUSTOM) customType ?: if (n.tag == "FACT") "Fact" else "Event" else null,
            date = date, placeId = placeId, description = description, isAlternative = alternative,
            gedcom = GedcomData(tag = tag, extras = extras.canonical()).takeIf { tag != null || extras.isNotEmpty() },
        )
    }

    /**
     * An `ASSO` under a person or a couple's family becomes an [Association] when it points to a
     * person and its role names a kum of [role] kind (SPEC §8.1). Returns false otherwise, and the
     * caller keeps it as GEDCOM.
     */
    private fun association(ownerId: String, n: GedcomNode, role: AssociationRole): Boolean {
        val kumId = n.pointer?.let { personIds[it] } ?: return false
        if (kumId == ownerId) return false
        val rela = n.child("RELA")
        val gedcom7Role = n.child("ROLE")
        val text = rela?.value?.trim() ?: gedcom7Role?.valueOf("PHRASE")?.trim()
        if (!GedcomTags.namesKum(text, role) && !GedcomTags.namesKum(gedcom7Role?.value, role)) return false
        if (associations.any { it.ownerId == ownerId && it.associateId == kumId && it.role == role }) return true

        val extras = mutableListOf<GedcomExtra>()
        for (c in n.children) when {
            c.tag == "_FTA_ID" -> Unit
            c === rela -> c.children.forEach { extras += extra("RELA", it) }
            c === gedcom7Role -> c.children.filter { it.tag != "PHRASE" }.forEach { extras += extra("RELA", it) }
            else -> extras += extra("", c)
        }
        val value = text?.ifEmpty { null }
        associations += Association(
            id = n.valueOf("_FTA_ID") ?: newId(), createdAt = now, updatedAt = now, contributor = contributor,
            ownerId = ownerId, associateId = kumId, role = role,
            gedcom = GedcomData(value = value, extras = extras.canonical()).takeIf { value != null || extras.isNotEmpty() },
        )
        return true
    }

    /** One [Place] per distinct `PLAC` text (or per `_FTA_ID`); `MAP` gives coordinates. */
    private fun place(n: GedcomNode, eventExtras: MutableList<GedcomExtra>): String? {
        val text = n.value?.trim().orEmpty()
        if (text.isEmpty() && n.child("_FTA_ID") == null) { eventExtras += extra("", n); return null }
        val id = n.valueOf("_FTA_ID") ?: placeByText[text] ?: newId()
        placeByText[text] = id
        if (id in places) {
            n.children.filter { it.tag !in setOf("_FTA_ID", "MAP") }.forEach { eventExtras += extra("PLAC", it) }
            return id
        }
        val parts = GedcomImport.placeParts(text)
        var lat: Double? = null
        var lng: Double? = null
        val extras = mutableListOf<GedcomExtra>()
        for (c in n.children) when (c.tag) {
            "_FTA_ID" -> Unit
            "MAP" -> {
                lat = coordinate(c.valueOf("LATI"), 'N', 'S')
                lng = coordinate(c.valueOf("LONG"), 'E', 'W')
                if (lat == null || lng == null || c.children.any { it.tag !in setOf("LATI", "LONG") }) { lat = null; lng = null; extras += extra("", c) }
            }
            else -> extras += extra("", c)
        }
        places[id] = Place(
            id = id, createdAt = now, updatedAt = now, contributor = contributor,
            name = parts[0] ?: text, municipality = parts[1], district = parts[2], country = parts[3], lat = lat, lng = lng,
            gedcom = GedcomData(value = text, extras = extras.canonical()),
        )
        return id
    }

    private fun coordinate(v: String?, positive: Char, negative: Char): Double? {
        val s = v?.trim()?.uppercase()?.ifEmpty { null } ?: return null
        val sign = when (s[0]) { positive -> 1.0; negative -> -1.0; else -> return s.toDoubleOrNull() }
        return s.substring(1).toDoubleOrNull()?.times(sign)
    }

    /**
     * Inline note, or a pointer to a shared `NOTE`/`SNOTE` record, as a note of [ownerId]. A
     * note's date is in `_FTA_DATE` and, as export writes it, also in front of the text.
     */
    private fun note(ownerId: String, n: GedcomNode): Note? {
        val pointer = n.pointer
        var text: String
        val extras = mutableListOf<GedcomExtra>()
        if (pointer != null) {
            val record = byXref[pointer] ?: return null
            text = record.value.orEmpty()
            // A shared note with more than text (sources, IDs) is also kept whole.
            if (record.children.isEmpty()) usedRecords += pointer
            n.children.filter { it.tag != "_FTA_DATE" }.forEach { extras += extra("", it) }
        } else {
            text = n.value.orEmpty()
            n.children.filter { it.tag != "_FTA_ID" && it.tag != "_FTA_DATE" }.forEach { extras += extra("", it) }
        }
        val dateText = n.valueOf("_FTA_DATE")?.trim()?.ifEmpty { null }
        dateText?.let { text = text.removePrefix(GedcomTags.datedNoteText(it, "")) }
        return Note(
            id = n.valueOf("_FTA_ID") ?: newId(), createdAt = now, updatedAt = now, contributor = contributor,
            ownerId = ownerId, text = text, date = dateText?.let { GedcomDates.parse(it) },
            gedcom = if (extras.isEmpty()) null else GedcomData(extras = extras.canonical()),
        )
    }

    /** An `OBJE` whose file is available becomes [Media]; otherwise it stays kept GEDCOM. */
    private fun mediaFromObje(n: GedcomNode): Media? {
        val resolver = resolver ?: return null
        val file = n.child("FILE") ?: return null
        val resolved = resolver.resolve(file.value?.trim().orEmpty()) ?: return null
        val extras = mutableListOf<GedcomExtra>()
        var caption: String? = n.valueOf("TITL")
        for (c in n.children) when (c.tag) {
            "_FTA_ID", "_FTA_FILE", "TITL" -> Unit
            "FILE" -> c.children.forEach { fc ->
                when (fc.tag) {
                    "TITL" -> caption = caption ?: fc.value
                    // FORM itself is written again from the media type; what is under it is kept.
                    "FORM" -> fc.children.forEach { extras += extra("FILE.FORM", it) }
                    else -> extras += extra("FILE", fc)
                }
            }
            else -> extras += extra("", c)
        }
        val path = file.value.orEmpty().trim()
        val m = Media(
            id = n.valueOf("_FTA_ID") ?: newId(), createdAt = now, updatedAt = now, contributor = contributor,
            fileName = n.valueOf("_FTA_FILE") ?: path.substringAfterLast('/').substringAfterLast('\\'),
            mimeType = resolved.mimeType, sha256 = resolved.sha256, width = resolved.width, height = resolved.height,
            caption = caption, gedcom = GedcomData(xref = n.xref, extras = extras.canonical()),
        )
        mediaList += m
        return m
    }

    private fun extra(under: String, n: GedcomNode) = GedcomExtra(under, GedcomLines.write(listOf(n)).toString().trimEnd())
}

/** Kept substructures grouped by where they go (file order inside a group), so the order does
 * not depend on where an export put them. */
private fun List<GedcomExtra>.canonical(): List<GedcomExtra> = sortedBy { it.under }
