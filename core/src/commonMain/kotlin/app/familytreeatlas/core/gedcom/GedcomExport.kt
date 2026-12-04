package app.familytreeatlas.core.gedcom

import app.familytreeatlas.core.date.GedcomDates
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.GedcomExtra
import app.familytreeatlas.core.model.Media
import app.familytreeatlas.core.model.Pedigree
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.mediaPath
import app.familytreeatlas.core.model.mediaFileExtension
import app.familytreeatlas.core.model.nowTimestamp

/**
 * GEDCOM 5.5.1 export, always UTF-8 (SPEC §8.1). Every record carries its ID as `_FTA_ID`, so
 * importing the file again (here or after someone else edits it) keeps identities. Data kept
 * from an earlier import is written back where it came from. Deleted records are left out.
 * Media are referenced as `media/<sha256>.<ext>`, the layout of `.fta.zip` and Drive.
 */
object GedcomExport {
    fun export(tree: TreeFile, appVersion: String, now: String = nowTimestamp(), submitterName: String? = null): String =
        Exporter(tree, appVersion, now, submitterName).run()
}

/** A GEDCOM structure being built. */
private class Node(val tag: String, var value: String? = null, val xref: String? = null) {
    val children = mutableListOf<Node>()
    fun add(tag: String, value: String? = null): Node = Node(tag, value).also { children += it }
    fun find(path: String): Node? {
        if (path.isEmpty()) return this
        var n: Node = this
        for (tag in path.split('.')) n = n.children.firstOrNull { it.tag == tag } ?: return null
        return n
    }
    fun build(): GedcomNode = GedcomNode(tag, value, xref, children.map { it.build() })
}

private class Exporter(
    private val tree: TreeFile,
    private val appVersion: String,
    private val now: String,
    private val submitterName: String?,
) {
    private val persons = tree.persons.filter { !it.deleted }
    private val families = tree.families.filter { !it.deleted }
    private val media = tree.media.filter { !it.deleted }
    private val places = tree.places.filter { !it.deleted }.associateBy { it.id }
    private val personSet = persons.mapTo(HashSet()) { it.id }
    private val familySet = families.mapTo(HashSet()) { it.id }
    private val links = tree.familyChildren.filter { !it.deleted && it.familyId in familySet && it.childId in personSet }
    private val eventsByOwner = tree.events.filter { !it.deleted }.groupBy { it.ownerId }
    private val notesByOwner = tree.notes.filter { !it.deleted }.groupBy { it.ownerId }
    private val personById = persons.associateBy { it.id }
    private val associationsByOwner = tree.associations.filter { !it.deleted && it.associateId in personSet }.groupBy { it.ownerId }

    private val reserved: MutableSet<String> = tree.gedcomRecords.mapNotNullTo(HashSet()) { XREF.find(it)?.groupValues?.get(1) }
    private val personX = xrefs(persons, "I")
    private val familyX = xrefs(families, "F")
    private val mediaX = xrefs(media, "O")

    fun run(): String {
        val out = mutableListOf<Node>()
        val submitter = tree.gedcomRecords.firstNotNullOfOrNull { SUBM.find(it)?.groupValues?.get(1) }
            ?: freeXref("U")
        out += header(submitter)
        persons.forEach { out += person(it) }
        families.forEach { f ->
            val n = Node("FAM", xref = familyX[f.id])
            n.add("_FTA_ID", f.id)
            n.add("_FTA_TYPE", f.type.name)
            f.partner1Id?.takeIf { it in personSet }?.let { n.add("HUSB", "@${personX[it]}@") }
            f.partner2Id?.takeIf { it in personSet }?.let { n.add("WIFE", "@${personX[it]}@") }
            links.filter { it.familyId == f.id }.forEach { link ->
                val chil = n.add("CHIL", "@${personX[link.childId]}@")
                link.gedcom?.extras?.filter { it.under == "CHIL" }?.forEach { chil.children += parse(it) }
            }
            eventsByOwner[f.id].orEmpty().forEach { event(n, it, GedcomTags.OTHER_FAMILY) }
            associations(n, f.id)
            notes(n, f.id)
            attach(n, f.gedcom?.extras)
            out += n
        }
        media.forEach { out += obje(it) }

        val text = StringBuilder()
        GedcomLines.write(out.map { it.build() }, 0, text)
        tree.gedcomRecords.forEach { text.append(it.trimEnd()).append('\n') }
        if (tree.gedcomRecords.none { SUBM.containsMatchIn(it) }) {
            GedcomLines.write(listOf(Node("SUBM", xref = submitter).apply {
                add("NAME", submitterName?.takeIf { it.isNotBlank() } ?: "Family Tree Atlas")
                add("_FTA_GENERATED", "Y")
            }.build()), 0, text)
        }
        text.append("0 TRLR\n")
        return text.toString().replace("\n", "\r\n")
    }

    private fun header(submitter: String) = Node("HEAD").apply {
        add("GEDC").apply { add("VERS", "5.5.1"); add("FORM", "LINEAGE-LINKED") }
        add("CHAR", "UTF-8")
        add("SOUR", "FAMILY_TREE_ATLAS").apply { add("NAME", "Family Tree Atlas"); add("VERS", appVersion) }
        headerDate(now)?.let { add("DATE", it) }
        add("SUBM", "@$submitter@")
        add("_FTA_TREE", tree.tree.id).apply {
            add("NAME", tree.tree.name)
            tree.tree.homePersonId?.let { personX[it] }?.let { add("_HOME", "@$it@") }
        }
    }

    private fun person(p: Person): Node {
        val n = Node("INDI", xref = personX[p.id])
        n.add("_FTA_ID", p.id)
        val nameValue = p.gedcom?.value?.takeIf { GedcomImport.nameStillValid(it, p.givenNames, p.surname) }
            ?: GedcomImport.formatName(p.givenNames, p.surname)
        n.add("NAME", nameValue).apply {
            p.givenNames?.let { add("GIVN", it) }
            p.surname?.let { add("SURN", it) }
            p.nickname?.let { add("NICK", it) }
        }
        p.birthSurname?.let { n.add("NAME", GedcomImport.formatName(p.givenNames, it)).add("TYPE", "maiden") }
        n.add("SEX", when (p.sex) { Sex.M -> "M"; Sex.F -> "F"; Sex.X -> "X"; Sex.U -> "U" })
        p.living?.let { n.add("_FTA_LIVING", if (it) "Y" else "N") }
        if (p.graveHidden) n.add("_FTA_GRAVE_HIDDEN", "Y")
        eventsByOwner[p.id].orEmpty().forEach { event(n, it, GedcomTags.OTHER_PERSON) }
        links.filter { it.childId == p.id }.forEach { link ->
            val famc = n.add("FAMC", "@${familyX[link.familyId]}@")
            val pediExtras = link.gedcom?.extras.orEmpty().any { it.under == "FAMC.PEDI" }
            when (link.pedigree) {
                Pedigree.BIRTH -> if (pediExtras) famc.add("PEDI", "birth")
                Pedigree.ADOPTED -> famc.add("PEDI", "adopted")
                Pedigree.FOSTER -> famc.add("PEDI", "foster")
                Pedigree.STEP, Pedigree.UNKNOWN -> famc.add("_FTA_PEDI", link.pedigree.name)
            }
            famc.add("_FTA_ID", link.id)
            link.gedcom?.extras?.filter { it.under == "FAMC" || it.under.startsWith("FAMC.") }?.forEach {
                famc.find(it.under.removePrefix("FAMC").removePrefix("."))?.children?.add(parse(it))
            }
        }
        families.filter { it.partner1Id == p.id || it.partner2Id == p.id }.forEach { n.add("FAMS", "@${familyX[it.id]}@") }
        media.filter { p.id in it.personIds }.forEach { n.add("OBJE", "@${mediaX[it.id]}@") }
        p.primaryPhotoId?.let { mediaX[it] }?.let { n.add("_FTA_PHOTO", "@$it@") }
        associations(n, p.id)
        notes(n, p.id)
        attach(n, p.gedcom?.extras)
        return n
    }

    private fun event(parent: Node, e: Event, otherNames: Map<String, String>) {
        val original = e.gedcom?.tag
        val tag = when {
            e.type == EventType.CUSTOM && original != null && original != "FACT" && otherNames[original] == e.customType -> original
            e.type == EventType.CUSTOM && original == "FACT" -> "FACT"
            e.type == EventType.CUSTOM -> "EVEN"
            e.type == EventType.BAPTISM && original == "CHR" -> "CHR"
            else -> GedcomTags.EXPORT_TAG.getValue(e.type)
        }
        val value = when {
            e.description != null -> e.description
            tag in GedcomTags.VALUE_TAGS -> null
            e.date == null && e.placeId == null -> "Y"
            else -> null
        }
        val n = parent.add(tag, value)
        n.add("_FTA_ID", e.id)
        if (tag == "EVEN" || tag == "FACT") e.customType?.let { n.add("TYPE", it) }
        e.date?.let { GedcomDates.format(it) }?.let { n.add("DATE", it) }
        e.placeId?.let { places[it] }?.let { place(n, it) }
        if (e.isAlternative) n.add("_FTA_ALT", "Y")
        notes(n, e.id)
        attach(n, e.gedcom?.extras)
    }

    private fun place(parent: Node, p: Place) {
        val n = parent.add("PLAC", placeText(p))
        n.add("_FTA_ID", p.id)
        if (p.lat != null && p.lng != null) {
            n.add("MAP").apply {
                add("LATI", (if (p.lat < 0) "S" else "N") + kotlin.math.abs(p.lat))
                add("LONG", (if (p.lng < 0) "W" else "E") + kotlin.math.abs(p.lng))
            }
        }
        attach(n, p.gedcom?.extras)
    }

    /** The original `PLAC` text if it still matches; else the shortest form that reads back the same. */
    private fun placeText(p: Place): String {
        val fields = listOf(p.name, p.municipality, p.district, p.country)
        p.gedcom?.value?.let { if (GedcomImport.placeParts(it) == fields) return it }
        val candidates = listOf(
            listOf(p.name),
            listOf(p.name, p.country),
            listOf(p.name, p.district, p.country),
            fields,
        )
        return candidates.map { parts -> parts.joinToString(", ") { it.orEmpty() } }
            .first { GedcomImport.placeParts(it) == fields }
    }

    /**
     * Kumovi as `ASSO` with `RELA`: a godparent under the godchild's `INDI`, a wedding witness under
     * the couple's `FAM` (GEDCOM 7 allows `ASSO` there; 5.5.1 only under `INDI`).
     */
    private fun associations(parent: Node, ownerId: String) {
        associationsByOwner[ownerId].orEmpty().forEach { a ->
            val n = parent.add("ASSO", "@${personX[a.associateId]}@")
            n.add("RELA", a.gedcom?.value ?: GedcomTags.relaFor(a.role, personById[a.associateId]?.sex))
            n.add("_FTA_ID", a.id)
            attach(n, a.gedcom?.extras)
        }
    }

    /**
     * GEDCOM notes have no date, so a note's date is written twice: in front of the text, which
     * other programs show ("1937: Built the house"), and as `_FTA_DATE`, by which import takes
     * it off the text again.
     */
    private fun notes(parent: Node, ownerId: String) {
        notesByOwner[ownerId].orEmpty().forEach { note ->
            val date = note.date?.let { GedcomDates.format(it) }
            val n = parent.add("NOTE", date?.let { GedcomTags.datedNoteText(it, note.text) } ?: note.text)
            n.add("_FTA_ID", note.id)
            date?.let { n.add("_FTA_DATE", it) }
            attach(n, note.gedcom?.extras)
        }
    }

    private fun obje(m: Media): Node {
        val n = Node("OBJE", xref = mediaX[m.id])
        n.add("_FTA_ID", m.id)
        val file = n.add("FILE", m.mediaPath)
        val form = file.add("FORM", mediaFileExtension(m.mimeType))
        m.caption?.let { file.add("TITL", it) }
        n.add("_FTA_FILE", m.fileName)
        m.gedcom?.extras?.forEach { e ->
            when (e.under) {
                "FILE.FORM" -> form.children += parse(e)
                "FILE" -> file.children += parse(e)
                else -> (n.find(e.under) ?: return@forEach).children += parse(e)
            }
        }
        return n
    }

    /** Puts kept substructures back under their parent; those whose parent is gone are dropped. */
    private fun attach(n: Node, extras: List<GedcomExtra>?) {
        extras?.forEach { e -> n.find(e.under)?.children?.add(parse(e)) }
    }

    private fun parse(e: GedcomExtra): Node = toNode(GedcomLines.parse(e.lines).records.first())

    private fun toNode(g: GedcomNode): Node = Node(g.tag, g.value, g.xref).also { n -> g.children.forEach { n.children += toNode(it) } }

    private fun <T : Record> xrefs(records: List<T>, prefix: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (r in records) {
            val wanted = when (r) {
                is Person -> r.gedcom?.xref
                is app.familytreeatlas.core.model.Family -> r.gedcom?.xref
                is Media -> r.gedcom?.xref
                else -> null
            }
            if (wanted != null && reserved.add(wanted)) out[r.id] = wanted
        }
        for (r in records) if (r.id !in out) out[r.id] = freeXref(prefix)
        return out
    }

    private var counter = 0
    private fun freeXref(prefix: String): String {
        while (true) {
            val x = "$prefix${++counter}"
            if (reserved.add(x)) return x
        }
    }

    private companion object {
        val XREF = Regex("^0 @([^@]+)@")
        val SUBM = Regex("^0 @([^@]+)@ SUBM")
        val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

        /** `2026-11-28T…` to `28 NOV 2026`. */
        fun headerDate(timestamp: String): String? {
            val y = timestamp.substring(0, 4).toIntOrNull() ?: return null
            val m = timestamp.substring(5, 7).toIntOrNull()?.takeIf { it in 1..12 } ?: return null
            val d = timestamp.substring(8, 10).toIntOrNull() ?: return null
            return "$d ${MONTHS[m - 1]} $y"
        }
    }
}
